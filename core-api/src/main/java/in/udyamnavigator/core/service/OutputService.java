package in.udyamnavigator.core.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;
import in.udyamnavigator.core.api.ApiModels.AuditRecordDto;
import in.udyamnavigator.core.api.ApiModels.StatusChangeDto;
import in.udyamnavigator.core.api.OutputModels.*;
import in.udyamnavigator.core.domain.AuditRecordEntity;
import in.udyamnavigator.core.domain.SessionEntity;
import in.udyamnavigator.core.domain.SessionFactEntity;
import in.udyamnavigator.core.domain.WorkflowState;
import in.udyamnavigator.core.repo.AuditRecordRepository;
import in.udyamnavigator.core.repo.SessionFactRepository;
import in.udyamnavigator.core.repo.SessionRepository;
import in.udyamnavigator.core.rules.RulesEngine;
import in.udyamnavigator.core.rules.RulesModels.EscalationResult;
import in.udyamnavigator.core.rules.RulesModels.EvaluationResult;
import in.udyamnavigator.core.rules.RulesModels.FactValue;
import in.udyamnavigator.core.rules.RulesModels.MissingItem;
import in.udyamnavigator.core.rules.RulesModels.RequirementResult;
import in.udyamnavigator.core.rules.RulesModels.RequirementRule;
import in.udyamnavigator.core.rules.RulesModels.RequirementStatus;
import in.udyamnavigator.core.util.IdentifierMasker;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;

/**
 * Deterministic Phase 5 outputs: Checklist, Mock Draft / Escalation Note,
 * and 10-section Decision Pack (JSON + watermarked PDF via OpenPDF).
 * Zero LLM calls; never files anything; never implies approval.
 */
@Service
public class OutputService {
    private static final String WATERMARK = "MOCK, NOT FILED, NOT AN APPROVAL";
    private static final BigDecimal CRORE = BigDecimal.valueOf(10_000_000L);
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<String>> LIST_STRING_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<StatusChangeDto>> LIST_DIFF_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<Object>> LIST_OBJECT_TYPE = new TypeReference<>() {};

    private static final Color INK = new Color(0x1A, 0x1A, 0x2E);
    private static final Color MUTED = new Color(0x55, 0x55, 0x55);
    private static final Color LINE = new Color(0xBB, 0xBB, 0xBB);
    private static final Color SURFACE = new Color(0xF2, 0xF2, 0xF2);
    private static final Color WM_COLOR = new Color(0xD8, 0xD8, 0xD8);

    private final SessionRepository sessionRepo;
    private final SessionFactRepository factRepo;
    private final AuditRecordRepository auditRepo;
    private final RulesEngine rulesEngine;
    private final QuestionBankService questionBank;
    private final ObjectMapper objectMapper;

    public OutputService(
            SessionRepository sessionRepo,
            SessionFactRepository factRepo,
            AuditRecordRepository auditRepo,
            RulesEngine rulesEngine,
            QuestionBankService questionBank,
            ObjectMapper objectMapper
    ) {
        this.sessionRepo = sessionRepo;
        this.factRepo = factRepo;
        this.auditRepo = auditRepo;
        this.rulesEngine = rulesEngine;
        this.questionBank = questionBank;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public ChecklistResponseDto getChecklist(UUID sessionId) {
        SessionEntity session = requireSession(sessionId);
        Map<String, FactValue> facts = loadFacts(sessionId);
        Map<String, Object> flags = fromJson(session.getFlagsJson(), MAP_TYPE, new LinkedHashMap<>());
        EvaluationResult eval = loadEvaluation(session, facts, flags);
        return buildChecklist(sessionId, facts, eval);
    }

    @Transactional
    public DraftOrEscalationDto generateDraftOrEscalation(UUID sessionId) {
        Instant now = Instant.now();
        SessionEntity session = requireSession(sessionId);
        Map<String, FactValue> facts = loadFacts(sessionId);
        Map<String, Object> flags = fromJson(session.getFlagsJson(), MAP_TYPE, new LinkedHashMap<>());
        EvaluationResult eval = loadEvaluation(session, facts, flags);
        ChecklistResponseDto checklist = buildChecklist(sessionId, facts, eval);
        List<OpenQuestionDto> openQuestions = buildOpenQuestions(eval, session.getLanguage());

        DraftOrEscalationDto result = buildDraftOrEscalation(session, facts, eval, checklist, openQuestions, now);
        WorkflowState nextState = "MOCK_DRAFT".equals(result.kind())
                ? WorkflowState.DRAFTED
                : WorkflowState.ESCALATED;
        session.setWorkflowState(nextState);
        session.setUpdatedAt(now);
        sessionRepo.save(session);

        String eventType = "MOCK_DRAFT".equals(result.kind())
                ? "DRAFT_GENERATED"
                : "ESCALATION_NOTE_GENERATED";
        appendAudit(sessionId, now, eventType, facts, eval);
        return result;
    }

    @Transactional
    public DecisionPackDto buildDecisionPack(UUID sessionId) {
        Instant now = Instant.now();
        SessionEntity session = requireSession(sessionId);
        Map<String, FactValue> facts = loadFacts(sessionId);
        Map<String, Object> flags = fromJson(session.getFlagsJson(), MAP_TYPE, new LinkedHashMap<>());
        EvaluationResult eval = loadEvaluation(session, facts, flags);
        ChecklistResponseDto checklist = buildChecklist(sessionId, facts, eval);
        List<OpenQuestionDto> openQuestions = buildOpenQuestions(eval, session.getLanguage());
        DraftOrEscalationDto draftOrEsc = buildDraftOrEscalation(session, facts, eval, checklist, openQuestions, now);

        if (session.getWorkflowState() == WorkflowState.EVALUATED
                || session.getWorkflowState() == WorkflowState.EXPLAINED) {
            session.setWorkflowState(WorkflowState.PACK_READY);
            session.setUpdatedAt(now);
            sessionRepo.save(session);
        }
        appendAudit(sessionId, now, "PACK_EXPORTED", facts, eval);

        List<AuditRecordDto> events = loadAudit(sessionId);
        List<StatusChangeDto> diffs = new ArrayList<>();
        for (AuditRecordDto ev : events) {
            diffs.addAll(ev.statusChanges());
        }

        // Scrub only string fact values so numeric INR amounts stay exact.
        Map<String, FactValue> safeFacts = new LinkedHashMap<>();
        for (Map.Entry<String, FactValue> entry : facts.entrySet()) {
            FactValue fv = entry.getValue();
            Object safeVal = (fv.value() instanceof String s) ? IdentifierMasker.scrub(s) : fv.value();
            safeFacts.put(entry.getKey(), new FactValue(safeVal, fv.source(), fv.confidence(), fv.confirmed()));
        }

        return new DecisionPackDto(
                new PackCoverDto(
                        session.getBusinessLabel() == null ? "Synthetic MSME Enterprise" : session.getBusinessLabel(),
                        sessionId,
                        now,
                        eval.rulesVersion(),
                        session.getLanguage(),
                        WATERMARK
                ),
                safeFacts,
                new PackDeterminationDto(
                        eval.status(),
                        eval.pathway(),
                        eval.pathwayStatus(),
                        eval.category(),
                        eval.categoryBasis(),
                        eval.ruleTrace(),
                        eval.ruleIds(),
                        eval.hasUnverifiedSources(),
                        eval.unverifiedSources()
                ),
                eval.requirements(),
                checklist,
                openQuestions,
                draftOrEsc,
                eval.escalations(),
                new AuditSummaryDto(events.size(), diffs, events),
                rulesEngine.getBundle().disclaimer()
        );
    }

    @Transactional
    public byte[] renderDecisionPackPdf(UUID sessionId) {
        DecisionPackDto pack = buildDecisionPack(sessionId);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 48, 48);
        PdfWriter writer = PdfWriter.getInstance(doc, out);
        writer.setPageEvent(new WatermarkEvent());
        doc.open();

        Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, INK);
        Font h2Font = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, INK);
        Font bodyFont = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, INK);
        Font mutedFont = FontFactory.getFont(FontFactory.HELVETICA, 8.5f, MUTED);
        Font headFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, INK);

        // 1. Cover
        Paragraph banner = new Paragraph(WATERMARK, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, MUTED));
        doc.add(banner);
        doc.add(new Paragraph("Udyam Navigator — Regulatory-Readiness Decision Pack", titleFont));
        doc.add(new Paragraph(
                "Business (synthetic): " + safePdf(pack.cover().businessLabel())
                        + "\nSession ID: " + pack.cover().sessionId()
                        + "\nGenerated: " + pack.cover().generatedAt()
                        + "\nRules Version: " + safePdf(pack.cover().rulesVersion())
                        + "\nLanguage: " + safePdf(pack.cover().language()),
                bodyFont
        ));
        doc.add(spacer());

        // 2. Confirmed business facts
        doc.add(new Paragraph("2. Business Facts (with Source & Confidence)", h2Font));
        PdfPTable factsTable = styledTable(new float[]{3.0f, 3.0f, 1.5f, 1.3f, 1.4f});
        addHeaderRow(factsTable, headFont, "Fact Key", "Value", "Source", "Confidence", "Confirmed");
        for (Map.Entry<String, FactValue> e : pack.confirmedFacts().entrySet()) {
            FactValue fv = e.getValue();
            addDataRow(factsTable, bodyFont,
                    e.getKey(),
                    formatPdfValue(e.getKey(), fv.value()),
                    fv.source(),
                    Math.round(fv.confidence() * 100) + "%",
                    fv.confirmed() ? "Yes" : "No");
        }
        if (pack.confirmedFacts().isEmpty()) {
            addSpanRow(factsTable, mutedFont, 5, "No business facts recorded yet.");
        }
        doc.add(factsTable);
        doc.add(spacer());

        // 3. Pathway & category determination + rule trace
        doc.add(new Paragraph("3. Pathway & Category Determination", h2Font));
        String basisText = pack.determination().categoryBasis() == null
                ? "N/A"
                : "Investment=" + pack.determination().categoryBasis().byInvestment()
                  + ", Turnover=" + pack.determination().categoryBasis().byTurnover();
        doc.add(new Paragraph(
                "Status: " + safePdf(pack.determination().status())
                        + " | Pathway: " + safePdf(pack.determination().pathway())
                        + " (" + safePdf(pack.determination().pathwayStatus()) + ")"
                        + " | Category: " + safePdf(pack.determination().category())
                        + " | Basis: " + basisText,
                bodyFont
        ));
        if (pack.determination().hasUnverifiedSources()) {
            doc.add(new Paragraph(
                    "Verification notice: Contains TODO-VERIFY sources: "
                            + String.join(", ", pack.determination().unverifiedSources()),
                    mutedFont
            ));
        }
        for (String line : pack.determination().ruleTrace()) {
            doc.add(new Paragraph("  - " + safePdf(line), mutedFont));
        }
        doc.add(spacer());

        // 4. Requirements table
        doc.add(new Paragraph("4. Requirements", h2Font));
        PdfPTable reqTable = styledTable(new float[]{2.0f, 3.0f, 1.8f, 3.6f});
        addHeaderRow(reqTable, headFont, "ID", "Requirement", "Status", "Reason / Source");
        for (RequirementResult r : pack.requirements()) {
            String src = r.source() == null ? "" : " [Source: " + safePdf(r.source().url()) + "]";
            addDataRow(reqTable, bodyFont,
                    r.id(),
                    safePdf(r.label()),
                    r.status().name(),
                    safePdf(r.reason()) + src);
        }
        if (pack.requirements().isEmpty()) {
            addSpanRow(reqTable, mutedFont, 4, "Not evaluated yet (missing/unconfirmed required facts).");
        }
        doc.add(reqTable);
        doc.add(spacer());

        // 5. Personalised checklist
        doc.add(new Paragraph(
                "5. Personalised Checklist (Present: " + pack.checklist().presentCount()
                        + ", Missing: " + pack.checklist().missingCount()
                        + ", Conditional: " + pack.checklist().conditionalCount() + ")",
                h2Font
        ));
        PdfPTable chkTable = styledTable(new float[]{2.5f, 3.2f, 1.6f, 2.7f});
        addHeaderRow(chkTable, headFont, "Requirement", "Document / Item", "State", "Notes");
        for (ChecklistItemDto c : pack.checklist().items()) {
            addDataRow(chkTable, bodyFont,
                    c.requirementId(),
                    safePdf(c.documentType()),
                    c.state().toUpperCase(Locale.ROOT),
                    safePdf(c.reason()));
        }
        doc.add(chkTable);
        doc.add(spacer());

        // 6. Open questions
        doc.add(new Paragraph("6. Open Questions & Clarifications Needed", h2Font));
        if (pack.openQuestions().isEmpty()) {
            doc.add(new Paragraph("None — all required facts are confirmed and resolved.", bodyFont));
        } else {
            for (OpenQuestionDto q : pack.openQuestions()) {
                doc.add(new Paragraph("  - [" + safePdf(q.id()) + "] " + safePdf(q.prompt()), bodyFont));
            }
        }
        doc.add(spacer());

        // 7. Mock submission draft or escalation note
        doc.add(new Paragraph("7. " + pack.draftOrEscalation().kind().replace('_', ' ') + " (" + WATERMARK + ")", h2Font));
        doc.add(new Paragraph(safePdf(pack.draftOrEscalation().summary()), bodyFont));
        if (!pack.draftOrEscalation().missingChecklistItems().isEmpty()) {
            doc.add(new Paragraph("Missing items: " + String.join(", ", pack.draftOrEscalation().missingChecklistItems()), mutedFont));
        }
        doc.add(spacer());

        // 8. Escalations
        doc.add(new Paragraph("8. Escalations & Suggested Authority", h2Font));
        if (pack.escalations().isEmpty()) {
            doc.add(new Paragraph("No escalations triggered.", bodyFont));
        } else {
            for (EscalationResult esc : pack.escalations()) {
                doc.add(new Paragraph(
                        "  - " + esc.code() + " (" + esc.severity() + "): " + safePdf(esc.reason())
                                + " | Authority: " + safePdf(esc.suggestedAuthority())
                                + " | Question: " + safePdf(esc.suggestedQuestion()),
                        bodyFont
                ));
            }
        }
        doc.add(spacer());

        // 9. Audit summary
        doc.add(new Paragraph("9. Audit Summary (" + pack.auditSummary().totalEvents() + " events)", h2Font));
        if (pack.auditSummary().statusChangesAndDiffs().isEmpty()) {
            doc.add(new Paragraph("No pathway or category changes recorded after initial evaluation.", bodyFont));
        } else {
            for (StatusChangeDto d : pack.auditSummary().statusChangesAndDiffs()) {
                doc.add(new Paragraph(
                        "  - " + safePdf(d.field()) + ": " + safePdf(d.before()) + " -> " + safePdf(d.after()),
                        bodyFont
                ));
            }
        }
        doc.add(spacer());

        // 10. Mandatory disclaimer (Section 13)
        doc.add(new Paragraph("10. Disclaimer", h2Font));
        doc.add(new Paragraph(safePdf(pack.disclaimer()), mutedFont));

        doc.close();
        return out.toByteArray();
    }

    private ChecklistResponseDto buildChecklist(
            UUID sessionId,
            Map<String, FactValue> facts,
            EvaluationResult eval
    ) {
        Map<String, RequirementRule> ruleMeta = new HashMap<>();
        for (RequirementRule rr : rulesEngine.getBundle().requirements()) {
            ruleMeta.put(rr.id(), rr);
        }

        List<ChecklistItemDto> items = new ArrayList<>();
        int present = 0;
        int missing = 0;
        int conditional = 0;
        int inapplicable = 0;

        for (RequirementResult rr : eval.requirements()) {
            RequirementRule meta = ruleMeta.get(rr.id());
            String category = meta == null ? "general" : meta.checklistCategory();
            String docType = meta == null ? "self_declaration" : meta.documentType();
            String state = mapChecklistState(rr.id(), rr.status(), facts);
            switch (state) {
                case "present" -> present++;
                case "missing" -> missing++;
                case "conditional" -> conditional++;
                default -> inapplicable++;
            }
            items.add(new ChecklistItemDto(
                    rr.id(),
                    rr.label(),
                    category,
                    docType,
                    rr.status().name(),
                    state,
                    rr.reason(),
                    rr.source()
            ));
        }

        return new ChecklistResponseDto(
                sessionId,
                eval.rulesVersion(),
                eval.pathway(),
                eval.category(),
                present,
                missing,
                conditional,
                inapplicable,
                items,
                rulesEngine.getBundle().disclaimer()
        );
    }

    private static String mapChecklistState(
            String reqId,
            RequirementStatus status,
            Map<String, FactValue> facts
    ) {
        return switch (status) {
            case INAPPLICABLE -> "inapplicable";
            case CONDITIONAL -> "conditional";
            case UNRESOLVED -> "missing";
            case APPLICABLE -> isSupportingFactPresent(reqId, facts) ? "present" : "missing";
        };
    }

    private static boolean isSupportingFactPresent(String reqId, Map<String, FactValue> facts) {
        return switch (reqId) {
            case "REQ-PAN" -> factEquals(facts, "has_pan", "true");
            case "REQ-GSTIN" -> factEquals(facts, "has_gstin", "true");
            case "REQ-AADHAAR-MOBILE" -> factEquals(facts, "signatory_mobile_linked_to_aadhaar", "yes");
            case "REQ-ACTIVITY-NIC" -> {
                FactValue fv = facts.get("activity_type");
                yield fv != null && fv.confirmed() && fv.value() != null
                        && !"unknown".equalsIgnoreCase(String.valueOf(fv.value()));
            }
            case "REQ-EQUIPMENT-CLASSIFICATION" -> {
                FactValue fv = facts.get("investment_inr");
                yield fv != null && fv.confirmed() && fv.value() != null;
            }
            case "REQ-EXISTING-UDYAM-RETRIEVE" -> factEquals(facts, "existing_registration_status", "udyam");
            case "REQ-UAM-MIGRATION" -> factEquals(facts, "existing_registration_status", "uam")
                    || factEquals(facts, "existing_registration_status", "em2");
            default -> false;
        };
    }

    private static boolean factEquals(Map<String, FactValue> facts, String key, String expected) {
        FactValue fv = facts.get(key);
        return fv != null && fv.confirmed() && fv.value() != null
                && expected.equalsIgnoreCase(String.valueOf(fv.value()));
    }

    private List<OpenQuestionDto> buildOpenQuestions(EvaluationResult eval, String lang) {
        String baseLang = questionBank.normalizeLanguage(lang);
        List<OpenQuestionDto> out = new ArrayList<>();
        for (MissingItem m : eval.missing()) {
            String prompt = questionBank.lookupPrompt(m.questionId(), baseLang);
            out.add(new OpenQuestionDto(
                    m.questionId(),
                    m.key(),
                    prompt == null ? "Please provide and confirm " + m.key() : prompt
            ));
        }
        for (RequirementResult r : eval.requirements()) {
            if (r.status() == RequirementStatus.UNRESOLVED) {
                out.add(new OpenQuestionDto(r.id(), r.id(), r.reason()));
            }
        }
        return out;
    }

    private DraftOrEscalationDto buildDraftOrEscalation(
            SessionEntity session,
            Map<String, FactValue> facts,
            EvaluationResult eval,
            ChecklistResponseDto checklist,
            List<OpenQuestionDto> openQuestions,
            Instant now
    ) {
        List<String> missingItems = checklist.items().stream()
                .filter(i -> "missing".equals(i.state()))
                .map(ChecklistItemDto::requirementId)
                .toList();
        boolean hasHighEscalation = eval.escalations().stream()
                .anyMatch(e -> "HIGH".equalsIgnoreCase(e.severity()));
        boolean mustEscalate = !"EVALUATED".equals(eval.status())
                || hasHighEscalation
                || "E".equals(eval.pathway())
                || "C".equals(eval.pathway())
                || "D".equals(eval.pathway())
                || !missingItems.isEmpty();

        if (mustEscalate) {
            String authority = eval.escalations().isEmpty()
                    ? "District Industries Centre (DIC) / Enterprise owner / Official Udyam Portal"
                    : eval.escalations().getFirst().suggestedAuthority();
            String summary = "Escalation handoff note prepared (" + WATERMARK + "). "
                    + "Do not file yet: "
                    + (!eval.escalations().isEmpty()
                        ? eval.escalations().size() + " escalation trigger(s) active. "
                        : "")
                    + (!missingItems.isEmpty()
                        ? missingItems.size() + " checklist item(s) missing or unresolved. "
                        : "")
                    + (!"EVALUATED".equals(eval.status())
                        ? "Evaluation status is " + eval.status() + "."
                        : "");
            return new DraftOrEscalationDto(
                    session.getId(),
                    WorkflowState.ESCALATED,
                    "ESCALATION_NOTE",
                    WATERMARK,
                    eval.rulesVersion(),
                    eval.pathway(),
                    eval.category(),
                    summary.trim(),
                    Map.of(),
                    missingItems,
                    eval.escalations(),
                    openQuestions.stream().map(OpenQuestionDto::prompt).toList(),
                    authority,
                    now,
                    rulesEngine.getBundle().disclaimer()
            );
        }

        // Safe synthetic mock draft fields (never collects Aadhaar/OTP/PAN numbers).
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("watermark", WATERMARK);
        fields.put("portal_target", "Official Udyam Registration Portal (self-declaration, free, not filed)");
        fields.put("business_label", session.getBusinessLabel() == null ? "Synthetic MSME Enterprise" : session.getBusinessLabel());
        fields.put("pathway", eval.pathway());
        fields.put("pathway_status", eval.pathwayStatus());
        fields.put("category", eval.category());
        for (Map.Entry<String, FactValue> e : facts.entrySet()) {
            Object val = e.getValue().value();
            fields.put(e.getKey(), (val instanceof String s) ? IdentifierMasker.scrub(s) : val);
        }

        String summary = "Mock Udyam preparation draft ready (" + WATERMARK + ") for Pathway "
                + eval.pathway() + ", Category " + eval.category()
                + ". Verify all figures on the official Udyam portal before any self-declaration.";
        return new DraftOrEscalationDto(
                session.getId(),
                WorkflowState.DRAFTED,
                "MOCK_DRAFT",
                WATERMARK,
                eval.rulesVersion(),
                eval.pathway(),
                eval.category(),
                summary,
                fields,
                List.of(),
                eval.escalations(),
                List.of(),
                "Official Udyam Registration Portal (self-declaration)",
                now,
                rulesEngine.getBundle().disclaimer()
        );
    }

    private void appendAudit(
            UUID sessionId,
            Instant now,
            String eventType,
            Map<String, FactValue> facts,
            EvaluationResult eval
    ) {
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
                toJson(List.of()),
                toJson(List.of()),
                toJson(eval.escalations())
        ));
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
            if (parsed != null) return parsed;
        }
        return rulesEngine.evaluate(facts, flags);
    }

    private List<AuditRecordDto> loadAudit(UUID sessionId) {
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
            return fallback;
        }
    }

    private <T> T fromJson(String json, Class<T> type, T fallback) {
        if (json == null || json.isBlank()) return fallback;
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static Paragraph spacer() {
        Paragraph p = new Paragraph(" ");
        p.setSpacingAfter(4);
        return p;
    }

    private static PdfPTable styledTable(float[] widths) {
        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100);
        table.setSpacingBefore(4);
        return table;
    }

    private static void addHeaderRow(PdfPTable table, Font font, String... cols) {
        for (String col : cols) {
            PdfPCell cell = new PdfPCell(new Phrase(col, font));
            cell.setBackgroundColor(SURFACE);
            cell.setBorderColor(LINE);
            cell.setPadding(4);
            table.addCell(cell);
        }
    }

    private static void addDataRow(PdfPTable table, Font font, String... cols) {
        for (String col : cols) {
            PdfPCell cell = new PdfPCell(new Phrase(col == null ? "" : col, font));
            cell.setBorderColor(LINE);
            cell.setPadding(4);
            table.addCell(cell);
        }
    }

    private static void addSpanRow(PdfPTable table, Font font, int span, String text) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setColspan(span);
        cell.setBorderColor(LINE);
        cell.setPadding(5);
        table.addCell(cell);
    }

    private static String formatPdfValue(String key, Object value) {
        if (value == null) return "-";
        if ("investment_inr".equals(key) || "turnover_inr".equals(key)) {
            try {
                BigDecimal bd = new BigDecimal(String.valueOf(value));
                BigDecimal cr = bd.divide(CRORE, 2, RoundingMode.HALF_UP);
                return "INR " + cr.toPlainString() + " cr (INR " + bd.toPlainString() + ")";
            } catch (NumberFormatException ex) {
                return safePdf(String.valueOf(value));
            }
        }
        return safePdf(String.valueOf(value));
    }

    // Standard Helvetica uses WinAnsi encoding; replace rupee/arrow symbols so OpenPDF never drops glyphs.
    private static String safePdf(String raw) {
        if (raw == null) return "-";
        return raw.replace("\u20B9", "INR ")
                .replace("\u2192", "->")
                .replace("\u2014", "-")
                .replace("\u2013", "-");
    }

    private static final class WatermarkEvent extends PdfPageEventHelper {
        private final Font wmFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 34, WM_COLOR);

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte canvas = writer.getDirectContentUnder();
            ColumnText.showTextAligned(
                    canvas,
                    Element.ALIGN_CENTER,
                    new Phrase("MOCK, NOT FILED", wmFont),
                    297.5f,
                    421f,
                    38f
            );
        }
    }
}
