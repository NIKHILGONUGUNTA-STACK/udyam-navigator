package in.udyamnavigator.core.api;

import in.udyamnavigator.core.api.ApiModels.*;
import in.udyamnavigator.core.api.OutputModels.*;
import in.udyamnavigator.core.rules.RulesModels.EvaluationResult;
import in.udyamnavigator.core.service.OutputService;
import in.udyamnavigator.core.service.SessionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class SessionController {
    private final SessionService sessionService;
    private final OutputService outputService;

    public SessionController(SessionService sessionService, OutputService outputService) {
        this.sessionService = sessionService;
        this.outputService = outputService;
    }

    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    public SessionViewDto createSession(@Valid @RequestBody(required = false) CreateSessionRequest req) {
        return sessionService.createSession(req);
    }

    @GetMapping("/sessions/{id}")
    public SessionViewDto getSession(@PathVariable UUID id) {
        return sessionService.getSession(id);
    }

    @PostMapping("/sessions/{id}/utterances")
    public SessionViewDto submitUtterance(
            @PathVariable UUID id,
            @Valid @RequestBody UtteranceRequest req
    ) {
        return sessionService.submitUtterance(id, req);
    }

    @PostMapping(value = "/sessions/{id}/voice", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SessionViewDto submitVoice(
            @PathVariable UUID id,
            @RequestPart("audio") MultipartFile audio,
            @RequestParam(value = "language", required = false) String language
    ) {
        return sessionService.submitVoice(id, audio, language);
    }

    @PutMapping("/sessions/{id}/facts/{key}")
    public SessionViewDto upsertFact(
            @PathVariable UUID id,
            @PathVariable String key,
            @Valid @RequestBody FactUpdateRequest req
    ) {
        return sessionService.upsertFact(id, key, req);
    }

    @GetMapping("/sessions/{id}/evaluation")
    public EvaluationResult getEvaluation(@PathVariable UUID id) {
        return sessionService.getEvaluation(id);
    }

    @GetMapping("/sessions/{id}/audit")
    public List<AuditRecordDto> getAudit(@PathVariable UUID id) {
        return sessionService.getAudit(id);
    }

    @PostMapping("/sessions/{id}/explain")
    public ExplainSessionResponse explainRequirements(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ExplainSessionRequest req
    ) {
        return sessionService.explainRequirements(id, req);
    }

    @GetMapping("/sessions/{id}/checklist")
    public ChecklistResponseDto getChecklist(@PathVariable UUID id) {
        return outputService.getChecklist(id);
    }

    @PostMapping("/sessions/{id}/draft")
    public DraftOrEscalationDto generateDraft(@PathVariable UUID id) {
        return outputService.generateDraftOrEscalation(id);
    }

    @GetMapping(value = {"/sessions/{id}/pack", "/sessions/{id}/pack.json"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public DecisionPackDto getPackJson(@PathVariable UUID id) {
        return outputService.buildDecisionPack(id);
    }

    @GetMapping(value = "/sessions/{id}/pack.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> getPackPdf(@PathVariable UUID id) {
        byte[] pdf = outputService.renderDecisionPackPdf(id);
        String filename = "udyam-decision-pack-" + id.toString().substring(0, 8) + ".pdf";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @PostMapping("/profiles/import")
    @ResponseStatus(HttpStatus.CREATED)
    public SessionViewDto importProfile(@Valid @RequestBody ImportProfileRequest req) {
        return sessionService.importProfile(req);
    }
}
