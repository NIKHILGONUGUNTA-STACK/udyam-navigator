package in.udyamnavigator.core.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.udyamnavigator.core.api.ApiModels.*;
import in.udyamnavigator.core.client.AiServiceClient;
import in.udyamnavigator.core.client.AiServiceClient.AsrOutcome;
import in.udyamnavigator.core.client.AiServiceClient.CitationDto;
import in.udyamnavigator.core.client.AiServiceClient.ExplainOutcome;
import in.udyamnavigator.core.client.AiServiceClient.ExtractOutcome;
import in.udyamnavigator.core.client.AiServiceClient.GuardOutcome;
import in.udyamnavigator.core.client.AiServiceClient.RetrieveOutcome;
import in.udyamnavigator.core.domain.AuditRecordEntity;
import in.udyamnavigator.core.domain.ConversationMessageEntity;
import in.udyamnavigator.core.domain.SessionEntity;
import in.udyamnavigator.core.domain.SessionFactEntity;
import in.udyamnavigator.core.domain.SessionFactId;
import in.udyamnavigator.core.domain.WorkflowState;
import in.udyamnavigator.core.repo.AuditRecordRepository;
import in.udyamnavigator.core.repo.ConversationMessageRepository;
import in.udyamnavigator.core.repo.SessionFactRepository;
import in.udyamnavigator.core.repo.SessionRepository;
import in.udyamnavigator.core.rules.RulesEngine;
import in.udyamnavigator.core.rules.RulesModels.EvaluationResult;
import in.udyamnavigator.core.rules.RulesModels.FactValue;
import in.udyamnavigator.core.rules.RulesModels.RequirementResult;
import in.udyamnavigator.core.rules.RulesModels.RequiredFactSpec;
import in.udyamnavigator.core.util.IdentifierMasker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@Service
public class SessionService {
    private static final Logger log = LoggerFactory.getLogger(SessionService.class);
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<String>> LIST_STRING_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<StatusChangeDto>> LIST_DIFF_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<Object>> LIST_OBJECT_TYPE = new TypeReference<>() {};

    private final SessionRepository sessionRepo;
    private final SessionFactRepository factRepo;
    private final AuditRecordRepository auditRepo;
    private final ConversationMessageRepository messageRepo;
    private final RulesEngine rulesEngine;
    private final QuestionBankService questionBank;
    private final AiServiceClient aiClient;
    private final ObjectMapper objectMapper;
    private final double asrMinConfidence;
    private final long maxAudioBytes;

    public SessionService(
            SessionRepository sessionRepo,
            SessionFactRepository factRepo,
            AuditRecordRepository auditRepo,
            ConversationMessageRepository messageRepo,
            RulesEngine rulesEngine,
            QuestionBankService questionBank,
            AiServiceClient aiClient,
            ObjectMapper objectMapper,
            @Value("${udyam.asr-min-confidence:0.70}") double asrMinConfidence,
            @Value("${udyam.max-audio-bytes:10485760}") long maxAudioBytes
    ) {
        this.sessionRepo = sessionRepo;
        this.factRepo = factRepo;
        this.auditRepo = auditRepo;
        this.messageRepo = messageRepo;
        this.rulesEngine = rulesEngine;
        this.questionBank = questionBank;
        this.aiClient = aiClient;
        this.objectMapper = objectMapper;
        this.asrMinConfidence = asrMinConfidence;
        this.maxAudioBytes = maxAudioBytes;
    }

    @Transactional
    public SessionViewDto createSession(CreateSessionRequest req) {
        Instant now = Instant.now();
        UUID id = UUID.randomUUID();
        String lang = questionBank.normalizeLanguage(req == null ? null : req.language());
        String label = req == null ? null : trimOrNull(req.businessLabel());
        SessionEntity session = new SessionEntity(id, lang, label, rulesEngine.getBundle().version(), now);
        sessionRepo.save(session);

        Map<String, FactValue> facts = Map.of();
        Map<String, Object> flags = Map.of();
        EvaluationResult eval = rulesEngine.evaluate(facts, flags);
        session.setLastEvaluationJson(toJson(eval));
        sessionRepo.save(session);

        NextQuestionDto nextQ = questionBank.selectNextQuestion(facts, flags, lang);
        if (nextQ != null) {
            appendMessage(id, "assistant", nextQ.prompt(), lang, "system", Map.of("question_id", nextQ.questionId()), now);
        }
        appendAudit(id, now, "SESSION_STARTED", facts, eval, List.of());

        return buildView(session, facts, flags, eval, List.of(), null, false);
    }

    @Transactional(readOnly = true)
    public SessionViewDto getSession(UUID sessionId) {
        SessionEntity session = requireSession(sessionId);
        Map<String, FactValue> facts = loadFacts(sessionId);
        Map<String, Object> flags = fromJson(session.getFlagsJson(), MAP_TYPE, new LinkedHashMap<>());
        EvaluationResult eval = loadEvaluation(session, facts, flags);
        return buildView(session, facts, flags, eval, List.of(), null, false);
    }

    @Transactional
    public SessionViewDto submitUtterance(UUID sessionId, UtteranceRequest req) {
        Instant now = Instant.now();
        SessionEntity session = requireSession(sessionId);
        String lang = req.language() == null || req.language().isBlank()
                ? session.getLanguage()
                : req.language().trim().toLowerCase();
        String source = normalizeSource(req.source(), "text");
        String scrubbed = IdentifierMasker.scrub(req.text());
        log.info("utterance session={} lang={} source={} text={}", sessionId, lang, source,
                scrubbed.length() > 120 ? scrubbed.substring(0, 120) : scrubbed);

        // Update session language if owner switched mid-session.
        session.setLanguage(lang);
        appendMessage(sessionId, "user", scrubbed, lang, source, Map.of(), now);

        Map<String, FactValue> facts = loadFacts(sessionId);
        Map<String, Object> flags = fromJson(session.getFlagsJson(), MAP_TYPE, new LinkedHashMap<>());
        EvaluationResult previousEval = loadEvaluation(session, facts, flags);

        // 0. Low-confidence voice retry tracking (Section 6.5 & 8 -> ESC-LOW-ASR at >= 2 failures).
        if ("voice".equals(source) && req.asrConfidence() != null) {
            if (req.asrConfidence() < asrMinConfidence) {
                return handleLowAsrFailure(session, facts, flags, previousEval, lang,
                        "Low speech recognition confidence (" + Math.round(req.asrConfidence() * 100) + "%).",
                        false, now);
            }
            flags.remove("low_asr_failures");
        }

        // 1. Scope & approval guard (T11, T12).
        GuardOutcome guard = aiClient.checkGuard(req.text(), lang);
        boolean aiUnavailable = guard.serviceUnavailable();
        if (!guard.allowed()) {
            flags.put("out_of_scope_query", true);
            session.setFlagsJson(toJson(flags));
            session.setUpdatedAt(now);
            EvaluationResult eval = rulesEngine.evaluate(facts, flags);
            session.setLastEvaluationJson(toJson(eval));
            sessionRepo.save(session);

            List<StatusChangeDto> diff = computeDiff(previousEval, eval);
            appendMessage(sessionId, "assistant", guard.reply(), lang, "system",
                    Map.of("guard_category", guard.category()), now.plusMillis(1));
            appendAudit(sessionId, now, "GUARD_BLOCKED_" + guard.category(), facts, eval, diff);
            return buildView(session, facts, flags, eval, diff,
                    new GuardNoticeDto(false, guard.category(), guard.reply(), guard.escalate()),
                    aiUnavailable);
        }

        // 2. Determine which question was active so clarification replies map accurately.
        NextQuestionDto pendingQ = questionBank.selectNextQuestion(facts, flags, lang);
        String expectedKey = pendingQ == null ? null : pendingQ.factKey();

        // 3. Extract structured facts from AI service (never decides eligibility).
        ExtractOutcome extracted = aiClient.extractFacts(req.text(), lang, expectedKey);
        aiUnavailable = aiUnavailable || extracted.serviceUnavailable();

        boolean conflictDetected = false;
        for (Map.Entry<String, FactValue> entry : extracted.facts().entrySet()) {
            String key = entry.getKey();
            if (!isKnownFactKey(key)) {
                continue;
            }
            FactValue incoming = new FactValue(
                    entry.getValue().value(),
                    source,
                    entry.getValue().confidence(),
                    false // Never auto-confirm extracted facts; owner confirms explicitly.
            );
            FactValue existing = facts.get(key);
            if (existing != null && existing.value() != null
                    && !sameValue(existing.value(), incoming.value())
                    && !existing.source().equalsIgnoreCase(incoming.source())) {
                flags.put("fact_conflict", true);
                conflictDetected = true;
                log.warn("conflict session={} fact={} existingSource={} incomingSource={}",
                        sessionId, key, existing.source(), incoming.source());
            } else {
                saveFact(sessionId, key, incoming, now);
                facts.put(key, incoming);
            }
        }

        // Merge ambiguity/safety flags from AI service.
        for (Map.Entry<String, Boolean> flagEntry : extracted.flags().entrySet()) {
            String fKey = flagEntry.getKey();
            if (Boolean.TRUE.equals(flagEntry.getValue())) {
                flags.put(fKey, true);
                if ("ambiguity_equipment_inclusion".equals(fKey)) {
                    int prevAttempts = toInt(flags.get("ambiguity_unresolved_attempts"));
                    flags.put("ambiguity_unresolved_attempts", prevAttempts + 1);
                }
            }
        }

        session.setFlagsJson(toJson(flags));
        EvaluationResult eval = rulesEngine.evaluate(facts, flags);
        List<StatusChangeDto> diff = computeDiff(previousEval, eval);
        session.setWorkflowState(nextWorkflowState(session.getWorkflowState(), facts, eval));
        session.setLastEvaluationJson(toJson(eval));
        session.setUpdatedAt(now);
        sessionRepo.save(session);

        NextQuestionDto nextQ = questionBank.selectNextQuestion(facts, flags, lang);
        String assistantReply = buildAssistantReply(conflictDetected, aiUnavailable, eval, nextQ, lang);
        appendMessage(sessionId, "assistant", assistantReply, lang, "system",
                nextQ == null ? Map.of() : Map.of("question_id", nextQ.questionId()), now.plusMillis(1));

        String eventType = conflictDetected ? "CONFLICT_DETECTED" : "UTTERANCE_PROCESSED";
        appendAudit(sessionId, now, eventType, facts, eval, diff);

        return buildView(session, facts, flags, eval, diff, null, aiUnavailable);
    }

    @Transactional
    public SessionViewDto submitVoice(UUID sessionId, MultipartFile audio, String language) {
        if (audio == null || audio.isEmpty()) {
            throw new IllegalArgumentException("Audio file is required and must not be empty.");
        }
        if (audio.getSize() > maxAudioBytes) {
            throw new IllegalArgumentException("Audio file exceeds max allowed size of " + maxAudioBytes + " bytes.");
        }
        Instant now = Instant.now();
        SessionEntity session = requireSession(sessionId);
        String lang = (language == null || language.isBlank()) ? session.getLanguage() : language.trim().toLowerCase();
        session.setLanguage(lang);

        byte[] bytes;
        try {
            bytes = audio.getBytes();
        } catch (Exception ex) {
            throw new IllegalArgumentException("Could not read uploaded audio file.");
        }

        AsrOutcome asr = aiClient.transcribeAudio(bytes, audio.getOriginalFilename(), audio.getContentType(), lang);
        if (asr.serviceUnavailable() || asr.transcript() == null || asr.transcript().isBlank()) {
            Map<String, FactValue> facts = loadFacts(sessionId);
            Map<String, Object> flags = fromJson(session.getFlagsJson(), MAP_TYPE, new LinkedHashMap<>());
            EvaluationResult prevEval = loadEvaluation(session, facts, flags);
            String reason = asr.serviceUnavailable()
                    ? "Speech-to-text service is unavailable."
                    : "Could not hear clear speech (provider=" + asr.provider() + ").";
            appendMessage(sessionId, "user", "[voice clip — no transcript available]", lang, "voice", Map.of(), now);
            return handleLowAsrFailure(session, facts, flags, prevEval, lang, reason, asr.serviceUnavailable(), now);
        }

        return submitUtterance(sessionId, new UtteranceRequest(asr.transcript(), asr.language(), "voice", asr.confidence()));
    }

    private SessionViewDto handleLowAsrFailure(
            SessionEntity session,
            Map<String, FactValue> facts,
            Map<String, Object> flags,
            EvaluationResult previousEval,
            String lang,
            String reason,
            boolean aiUnavailable,
            Instant now
    ) {
        int failures = toInt(flags.get("low_asr_failures")) + 1;
        flags.put("low_asr_failures", failures);
        session.setFlagsJson(toJson(flags));
        EvaluationResult eval = rulesEngine.evaluate(facts, flags);
        List<StatusChangeDto> diff = computeDiff(previousEval, eval);
        session.setLastEvaluationJson(toJson(eval));
        session.setUpdatedAt(now);
        sessionRepo.save(session);

        String reply = failures >= 2
                ? reason + " After two retries, please type your answer directly or ask a human helper (CSC/family member)."
                : reason + " Please repeat clearly, or switch to Type instead.";
        appendMessage(session.getId(), "assistant", reply, lang, "system", Map.of("low_asr_failures", failures), now.plusMillis(1));
        appendAudit(session.getId(), now, "LOW_ASR_CONFIDENCE", facts, eval, diff);
        return buildView(session, facts, flags, eval, diff, null, aiUnavailable);
    }

    @Transactional
    public SessionViewDto upsertFact(UUID sessionId, String factKey, FactUpdateRequest req) {
        if (!isKnownFactKey(factKey)) {
            throw new IllegalArgumentException("Unknown fact key: " + factKey);
        }
        Instant now = Instant.now();
        SessionEntity session = requireSession(sessionId);
        Map<String, FactValue> facts = loadFacts(sessionId);
        Map<String, Object> flags = fromJson(session.getFlagsJson(), MAP_TYPE, new LinkedHashMap<>());
        EvaluationResult previousEval = loadEvaluation(session, facts, flags);

        String source = normalizeSource(req.source(), "manual");
        double confidence = req.confidence() == null ? 1.0 : req.confidence();
        boolean confirmed = req.confirmed() == null || req.confirmed();
        boolean resolveConflict = Boolean.TRUE.equals(req.resolveConflict());

        Object existingRaw = facts.containsKey(factKey) ? facts.get(factKey).value() : null;
        Object incomingValue = req.value() == null ? existingRaw : req.value();
        FactValue incoming = new FactValue(incomingValue, source, confidence, confirmed);

        // Detect cross-source conflict unless owner explicitly resolves it (T10).
        FactValue existing = facts.get(factKey);
        if (!resolveConflict && existing != null && existing.value() != null
                && !sameValue(existing.value(), incomingValue)
                && !existing.source().equalsIgnoreCase(source)
                && ("doc".equalsIgnoreCase(source) || "doc".equalsIgnoreCase(existing.source()))) {
            flags.put("fact_conflict", true);
            session.setFlagsJson(toJson(flags));
            EvaluationResult conflictEval = rulesEngine.evaluate(facts, flags);
            List<StatusChangeDto> diff = computeDiff(previousEval, conflictEval);
            session.setLastEvaluationJson(toJson(conflictEval));
            session.setUpdatedAt(now);
            sessionRepo.save(session);
            appendAudit(sessionId, now, "CONFLICT_DETECTED", facts, conflictEval, diff);
            return buildView(session, facts, flags, conflictEval, diff, null, false);
        }

        if (resolveConflict) {
            flags.remove("fact_conflict");
        }
        saveFact(sessionId, factKey, incoming, now);
        facts.put(factKey, incoming);

        // Per Section 5.5: any fact change from EVALUATED onward returns through CONFIRMING,
        // re-runs the deterministic engine, and logs the diff.
        if (session.getWorkflowState().ordinal() >= WorkflowState.EVALUATED.ordinal()) {
            session.setWorkflowState(WorkflowState.CONFIRMING);
        }
        session.setFlagsJson(toJson(flags));
        EvaluationResult eval = rulesEngine.evaluate(facts, flags);
        List<StatusChangeDto> diff = computeDiff(previousEval, eval);
        session.setWorkflowState(nextWorkflowState(session.getWorkflowState(), facts, eval));
        session.setLastEvaluationJson(toJson(eval));
        session.setUpdatedAt(now);
        sessionRepo.save(session);

        appendAudit(sessionId, now, "FACT_UPDATED", facts, eval, diff);
        return buildView(session, facts, flags, eval, diff, null, false);
    }

    @Transactional
    public SessionViewDto importProfile(ImportProfileRequest req) {
        Instant now = Instant.now();
        UUID id = UUID.randomUUID();
        String lang = questionBank.normalizeLanguage(req.language());
        SessionEntity session = new SessionEntity(id, lang, trimOrNull(req.businessLabel()),
                rulesEngine.getBundle().version(), now);
        sessionRepo.save(session);

        Map<String, FactValue> facts = new LinkedHashMap<>();
        if (req.facts() != null) {
            for (Map.Entry<String, FactValue> entry : req.facts().entrySet()) {
                if (!isKnownFactKey(entry.getKey())) {
                    throw new IllegalArgumentException("Unknown fact key in imported profile: " + entry.getKey());
                }
                FactValue fv = entry.getValue();
                saveFact(id, entry.getKey(), fv, now);
                facts.put(entry.getKey(), fv);
            }
        }

        Map<String, Object> flags = new LinkedHashMap<>();
        if (req.flags() != null) {
            flags.putAll(req.flags());
        }
        session.setFlagsJson(toJson(flags));
        EvaluationResult eval = rulesEngine.evaluate(facts, flags);
        session.setWorkflowState(nextWorkflowState(session.getWorkflowState(), facts, eval));
        session.setLastEvaluationJson(toJson(eval));
        sessionRepo.save(session);

        appendAudit(id, now, "PROFILE_IMPORTED", facts, eval, List.of());
        return buildView(session, facts, flags, eval, List.of(), null, false);
    }

    @Transactional(readOnly = true)
    public EvaluationResult getEvaluation(UUID sessionId) {
        SessionEntity session = requireSession(sessionId);
        Map<String, FactValue> facts = loadFacts(sessionId);
        Map<String, Object> flags = fromJson(session.getFlagsJson(), MAP_TYPE, new LinkedHashMap<>());
        return loadEvaluation(session, facts, flags);
    }

    @Transactional
    public ExplainSessionResponse explainRequirements(UUID sessionId, ExplainSessionRequest req) {
        Instant now = Instant.now();
        SessionEntity session = requireSession(sessionId);
        Map<String, FactValue> facts = loadFacts(sessionId);
        Map<String, Object> flags = fromJson(session.getFlagsJson(), MAP_TYPE, new LinkedHashMap<>());
        EvaluationResult eval = loadEvaluation(session, facts, flags);

        if (!"EVALUATED".equals(eval.status()) || eval.requirements().isEmpty()) {
            throw new IllegalArgumentException("Session must be EVALUATED before explaining requirements.");
        }

        String requestedId = req == null ? null : trimOrNull(req.requirementId());
        List<RequirementResult> targets = requestedId == null
                ? eval.requirements()
                : eval.requirements().stream().filter(r -> r.id().equals(requestedId)).toList();
        if (targets.isEmpty()) {
            throw new NotFoundException("Requirement not found in evaluation: " + requestedId);
        }

        List<ExplanationItemDto> items = new ArrayList<>();
        Set<String> citedSources = new LinkedHashSet<>();
        boolean anyGrounded = false;
        boolean anyRefused = false;
        for (RequirementResult rr : targets) {
            String query = rr.label() + " " + rr.reason();
            String sourceFilter = (rr.source() != null && rr.source().id() != null && !rr.source().id().isBlank())
                    ? rr.source().id()
                    : null;
            RetrieveOutcome retrieved = aiClient.retrievePassages(query, sourceFilter, 3);
            ExplainOutcome explained = aiClient.explainRequirement(
                    rr.id(),
                    rr.status().name(),
                    rr.reason(),
                    session.getLanguage(),
                    retrieved.passages()
            );
            boolean aiUnavailable = retrieved.serviceUnavailable() || explained.serviceUnavailable();
            if (explained.grounded() && !explained.refused()) {
                anyGrounded = true;
                for (CitationDto c : explained.citations()) {
                    citedSources.add(c.passageId());
                }
            } else {
                anyRefused = true;
            }
            items.add(new ExplanationItemDto(
                    rr.id(),
                    rr.status().name(),
                    explained.explanation(),
                    explained.citations(),
                    explained.unverifiedCitations(),
                    explained.citationCoverage(),
                    explained.grounded(),
                    explained.refused(),
                    explained.escalate(),
                    aiUnavailable,
                    retrieved.passages().size(),
                    rulesEngine.getBundle().disclaimer()
            ));
        }

        if (anyGrounded && session.getWorkflowState() == WorkflowState.EVALUATED) {
            session.setWorkflowState(WorkflowState.EXPLAINED);
        }
        session.setUpdatedAt(now);
        sessionRepo.save(session);

        String eventType = anyRefused && !anyGrounded ? "EXPLANATION_REFUSED" : "REQUIREMENT_EXPLAINED";
        appendAuditWithCustomSources(sessionId, now, eventType, facts, eval, List.of(), List.copyOf(citedSources));

        return new ExplainSessionResponse(
                sessionId,
                session.getWorkflowState(),
                List.copyOf(items),
                rulesEngine.getBundle().disclaimer()
        );
    }

    @Transactional(readOnly = true)
    public List<AuditRecordDto> getAudit(UUID sessionId) {
        requireSession(sessionId);
        return auditRepo.findBySessionIdOrderByEventTimeAsc(sessionId).stream()
                .map(a -> new AuditRecordDto(
                        a.getId(),
                        a.getSessionId(),
                        a.getEventTime(),
                        a.getEventType(),
                        fromJson(a.getFactsSnapshot(), MAP_TYPE, Map.of()),
                        a.getRulesVersion(),
                        fromJson(a.getRuleIds(), LIST_STRING_TYPE, List.of()),
                        fromJson(a.getSources(), LIST_STRING_TYPE, List.of()),
                        fromJson(a.getStatusChanges(), LIST_DIFF_TYPE, List.of()),
                        fromJson(a.getEscalations(), LIST_OBJECT_TYPE, List.of())
                ))
                .toList();
    }

    private WorkflowState nextWorkflowState(WorkflowState current, Map<String, FactValue> facts, EvaluationResult eval) {
        if ("EVALUATED".equals(eval.status())) {
            return WorkflowState.EVALUATED;
        }
        if (facts.isEmpty()) {
            return current == WorkflowState.STARTED ? WorkflowState.STARTED : WorkflowState.COLLECTING_FACTS;
        }
        boolean anyUnconfirmed = facts.values().stream().anyMatch(f -> f.value() != null && !f.confirmed());
        return anyUnconfirmed ? WorkflowState.CONFIRMING : WorkflowState.COLLECTING_FACTS;
    }

    private String buildAssistantReply(
            boolean conflictDetected,
            boolean aiUnavailable,
            EvaluationResult eval,
            NextQuestionDto nextQ,
            String lang
    ) {
        if (conflictDetected) {
            return "I found conflicting values from different sources. Please confirm which value is correct before continuing — this conflict has been flagged for review.";
        }
        if (aiUnavailable && nextQ != null) {
            return "Fact extraction service is temporarily unavailable, so please confirm or enter the value directly in the Facts panel. " + nextQ.prompt();
        }
        if (nextQ != null) {
            return nextQ.prompt();
        }
        if ("EVALUATED".equals(eval.status())) {
            return String.format(
                    "Evaluation complete (rules %s): Pathway %s (%s), Category %s. Review requirements, rule trace, and disclaimers on the right. This is a guidance result only, not an approval.",
                    eval.rulesVersion(), eval.pathway(), eval.pathwayStatus(), eval.category()
            );
        }
        return "Some details remain unresolved. Please review the escalation notice and confirm the missing item.";
    }

    private List<StatusChangeDto> computeDiff(EvaluationResult before, EvaluationResult after) {
        List<StatusChangeDto> changes = new ArrayList<>();
        if (before == null || after == null) {
            return changes;
        }
        diffField(changes, "status", before.status(), after.status());
        diffField(changes, "pathway", before.pathway(), after.pathway());
        diffField(changes, "category", before.category(), after.category());
        Map<String, String> beforeReqs = new LinkedHashMap<>();
        for (RequirementResult r : before.requirements()) {
            beforeReqs.put(r.id(), r.status().name());
        }
        for (RequirementResult r : after.requirements()) {
            diffField(changes, "requirement:" + r.id(), beforeReqs.get(r.id()), r.status().name());
        }
        return changes;
    }

    private static void diffField(List<StatusChangeDto> out, String field, String before, String after) {
        if (!Objects.equals(before, after)) {
            out.add(new StatusChangeDto(field, before, after));
        }
    }

    private void saveFact(UUID sessionId, String key, FactValue fv, Instant now) {
        String valueJson = fv.value() == null ? null : toJson(fv.value());
        SessionFactId pk = new SessionFactId(sessionId, key);
        SessionFactEntity entity = factRepo.findById(pk)
                .map(existing -> {
                    existing.setFactValueJson(valueJson);
                    existing.setSource(fv.source());
                    existing.setConfidence(fv.confidence());
                    existing.setConfirmed(fv.confirmed());
                    existing.setUpdatedAt(now);
                    return existing;
                })
                .orElseGet(() -> new SessionFactEntity(
                        sessionId, key, valueJson, fv.source(), fv.confidence(), fv.confirmed(), now));
        factRepo.save(entity);
    }

    private void appendMessage(
            UUID sessionId, String role, String text, String lang, String source, Map<String, Object> meta, Instant now
    ) {
        messageRepo.save(new ConversationMessageEntity(
                UUID.randomUUID(), sessionId, role, text, lang, source, toJson(meta), now));
    }

    private void appendAudit(
            UUID sessionId,
            Instant now,
            String eventType,
            Map<String, FactValue> facts,
            EvaluationResult eval,
            List<StatusChangeDto> diff
    ) {
        Set<String> sources = new LinkedHashSet<>();
        for (RequirementResult rr : eval.requirements()) {
            if (rr.source() != null && rr.source().id() != null && !rr.source().id().isBlank()) {
                sources.add(rr.source().id());
            }
        }
        appendAuditWithCustomSources(sessionId, now, eventType, facts, eval, diff, List.copyOf(sources));
    }

    private void appendAuditWithCustomSources(
            UUID sessionId,
            Instant now,
            String eventType,
            Map<String, FactValue> facts,
            EvaluationResult eval,
            List<StatusChangeDto> diff,
            List<String> sources
    ) {
        // Scrub only string values (never numeric INR amounts like 140000000) so audit JSON
        // stays valid and financial figures remain exact for auditing.
        Map<String, FactValue> safeSnapshot = new LinkedHashMap<>();
        for (Map.Entry<String, FactValue> entry : facts.entrySet()) {
            FactValue fv = entry.getValue();
            Object safeVal = (fv.value() instanceof String s) ? IdentifierMasker.scrub(s) : fv.value();
            safeSnapshot.put(entry.getKey(), new FactValue(safeVal, fv.source(), fv.confidence(), fv.confirmed()));
        }
        auditRepo.save(new AuditRecordEntity(
                UUID.randomUUID(),
                sessionId,
                now,
                eventType,
                toJson(safeSnapshot),
                eval.rulesVersion(),
                toJson(eval.ruleIds()),
                toJson(sources),
                toJson(diff),
                toJson(eval.escalations())
        ));
    }

    private SessionViewDto buildView(
            SessionEntity session,
            Map<String, FactValue> facts,
            Map<String, Object> flags,
            EvaluationResult eval,
            List<StatusChangeDto> diff,
            GuardNoticeDto guardNotice,
            boolean aiUnavailable
    ) {
        List<MessageDto> messages = messageRepo.findBySessionIdOrderByCreatedAtAsc(session.getId()).stream()
                .map(m -> new MessageDto(m.getId(), m.getRole(), m.getText(), m.getLanguage(), m.getSource(), m.getCreatedAt()))
                .toList();
        return new SessionViewDto(
                session.getId(),
                session.getLanguage(),
                session.getBusinessLabel(),
                session.getWorkflowState(),
                session.getRulesVersion(),
                facts,
                flags,
                questionBank.selectNextQuestion(facts, flags, session.getLanguage()),
                eval,
                messages,
                diff,
                guardNotice,
                aiUnavailable,
                rulesEngine.getBundle().disclaimer(),
                session.getCreatedAt(),
                session.getUpdatedAt()
        );
    }

    private SessionEntity requireSession(UUID id) {
        return sessionRepo.findById(id)
                .orElseThrow(() -> new NotFoundException("Session not found: " + id));
    }

    private Map<String, FactValue> loadFacts(UUID sessionId) {
        Map<String, FactValue> out = new LinkedHashMap<>();
        for (SessionFactEntity e : factRepo.findByIdSessionIdOrderByIdFactKeyAsc(sessionId)) {
            Object val = e.getFactValueJson() == null ? null : fromJson(e.getFactValueJson(), Object.class, null);
            out.put(e.getFactKey(), new FactValue(val, e.getSource(), e.getConfidence(), e.isConfirmed()));
        }
        return out;
    }

    private EvaluationResult loadEvaluation(SessionEntity session, Map<String, FactValue> facts, Map<String, Object> flags) {
        if (session.getLastEvaluationJson() != null) {
            EvaluationResult parsed = fromJson(session.getLastEvaluationJson(), EvaluationResult.class, null);
            if (parsed != null) {
                return parsed;
            }
        }
        return rulesEngine.evaluate(facts, flags);
    }

    private boolean isKnownFactKey(String key) {
        for (RequiredFactSpec spec : rulesEngine.getBundle().requiredFacts()) {
            if (spec.key().equals(key)) {
                return true;
            }
        }
        return false;
    }

    private static boolean sameValue(Object a, Object b) {
        if (a == null || b == null) {
            return a == b;
        }
        try {
            return new BigDecimal(String.valueOf(a)).compareTo(new BigDecimal(String.valueOf(b))) == 0;
        } catch (NumberFormatException ex) {
            return String.valueOf(a).equalsIgnoreCase(String.valueOf(b));
        }
    }

    private static int toInt(Object raw) {
        if (raw instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(String.valueOf(raw));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private static String normalizeSource(String source, String fallback) {
        if (source == null || source.isBlank()) return fallback;
        String s = source.trim().toLowerCase();
        return List.of("voice", "doc", "manual", "text").contains(s) ? s : fallback;
    }

    private static String trimOrNull(String s) {
        if (s == null || s.isBlank()) return null;
        return s.trim();
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize JSON", ex);
        }
    }

    private <T> T fromJson(String json, TypeReference<T> type, T fallback) {
        if (json == null || json.isBlank()) return fallback;
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception ex) {
            log.warn("Failed to parse JSON column: {}", ex.getMessage());
            return fallback;
        }
    }

    private <T> T fromJson(String json, Class<T> type, T fallback) {
        if (json == null || json.isBlank()) return fallback;
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception ex) {
            log.warn("Failed to parse JSON column: {}", ex.getMessage());
            return fallback;
        }
    }
}
