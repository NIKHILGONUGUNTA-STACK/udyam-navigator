package in.udyamnavigator.core.api;

import in.udyamnavigator.core.api.ApiModels.*;
import in.udyamnavigator.core.rules.RulesModels.EvaluationResult;
import in.udyamnavigator.core.service.SessionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class SessionController {
    private final SessionService sessionService;

    public SessionController(SessionService sessionService) {
        this.sessionService = sessionService;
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

    @PostMapping("/profiles/import")
    @ResponseStatus(HttpStatus.CREATED)
    public SessionViewDto importProfile(@Valid @RequestBody ImportProfileRequest req) {
        return sessionService.importProfile(req);
    }
}
