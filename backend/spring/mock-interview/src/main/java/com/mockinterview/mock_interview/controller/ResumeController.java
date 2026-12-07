package com.mockinterview.mock_interview.controller;

import com.mockinterview.mock_interview.dto.ats.*;
import com.mockinterview.mock_interview.dto.resume.ResumeDto;
import com.mockinterview.mock_interview.entity.User;
import com.mockinterview.mock_interview.repository.UserRepository;
import com.mockinterview.mock_interview.service.ResumeService;
import com.mockinterview.mock_interview.service.ats.ResumeAnalysisService;
import com.mockinterview.mock_interview.service.ats.ResumeValidationException;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/resume")
public class ResumeController {

    private final ResumeService resumeService;
    private final ResumeAnalysisService resumeAnalysisService;
    private final UserRepository userRepository;

    public ResumeController(ResumeService resumeService,
                            ResumeAnalysisService resumeAnalysisService,
                            UserRepository userRepository) {
        this.resumeService = resumeService;
        this.resumeAnalysisService = resumeAnalysisService;
        this.userRepository = userRepository;
    }

    @PostMapping("/upload")
    public ResponseEntity<ResumeDto> uploadResume(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestParam("file") MultipartFile file) throws Exception {
        Integer userId = resolveUserId(userDetails);
        return ResponseEntity.ok(resumeService.uploadResume(userId, file));
    }

    @GetMapping
    public ResponseEntity<ResumeDto> getResume(@AuthenticationPrincipal UserDetails userDetails) {
        Integer userId = resolveUserId(userDetails);
        ResumeDto resume = resumeService.getResumeByUserId(userId);
        if (resume == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(resume);
    }

    @GetMapping("/list")
    public ResponseEntity<List<ResumeDto>> listResumes(@AuthenticationPrincipal UserDetails userDetails) {
        Integer userId = resolveUserId(userDetails);
        return ResponseEntity.ok(resumeService.getResumesByUserId(userId));
    }

    @GetMapping("/{resumeId}/content")
    public ResponseEntity<byte[]> getResumeContent(
            @AuthenticationPrincipal UserDetails userDetails, @PathVariable Integer resumeId) {
        var resume = resumeService.getOwnedResume(resumeId, resolveUserId(userDetails));
        return ResponseEntity.ok()
                .header("Cache-Control", "private, no-store")
                .contentType(org.springframework.http.MediaType.APPLICATION_OCTET_STREAM)
                .body(resumeService.downloadResumeBytes(resume));
    }

    @DeleteMapping
    public ResponseEntity<Void> deleteResume(@AuthenticationPrincipal UserDetails userDetails) {
        Integer userId = resolveUserId(userDetails);
        resumeService.deleteResumeByUserId(userId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{resumeId}")
    public ResponseEntity<Void> deleteResumeById(
            @AuthenticationPrincipal UserDetails userDetails,
            @PathVariable Integer resumeId) {
        Integer userId = resolveUserId(userDetails);
        resumeService.deleteResumeById(userId, resumeId);
        return ResponseEntity.noContent().build();
    }

    // ─── ATS Analysis Endpoints ─────────────────────────────────────────────────

    @PostMapping("/analyze")
    public ResponseEntity<ResumeAnalysisResponseDto> analyzeResume(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody ResumeAnalysisRequestDto request) {
        Integer userId = resolveUserId(userDetails);
        return ResponseEntity.ok(resumeAnalysisService.analyze(userId, request));
    }

    @GetMapping("/analysis/{analysisId}")
    public ResponseEntity<ResumeAnalysisResponseDto> getAnalysis(
            @AuthenticationPrincipal UserDetails userDetails,
            @PathVariable Long analysisId) {
        Integer userId = resolveUserId(userDetails);
        return ResponseEntity.ok(resumeAnalysisService.getAnalysis(analysisId, userId));
    }

    @GetMapping("/analysis/{analysisId}/status")
    public ResponseEntity<Map<String, Object>> getAnalysisStatus(
            @AuthenticationPrincipal UserDetails userDetails,
            @PathVariable Long analysisId) {
        Integer userId = resolveUserId(userDetails);
        return ResponseEntity.ok(resumeAnalysisService.getAnalysisStatus(analysisId, userId));
    }

    @GetMapping("/analysis/history")
    public ResponseEntity<Page<AnalysisHistoryItemDto>> getHistory(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Integer userId = resolveUserId(userDetails);
        return ResponseEntity.ok(resumeAnalysisService.getHistory(userId, page, size));
    }

    @DeleteMapping("/analysis/{analysisId}")
    public ResponseEntity<Void> deleteAnalysis(
            @AuthenticationPrincipal UserDetails userDetails,
            @PathVariable Long analysisId) {
        Integer userId = resolveUserId(userDetails);
        resumeAnalysisService.deleteAnalysis(analysisId, userId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/analysis/compare")
    public ResponseEntity<AnalysisComparisonResponseDto> compareAnalyses(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody AnalysisComparisonRequestDto request) {
        Integer userId = resolveUserId(userDetails);
        if (request.getPreviousAnalysisId() == null || request.getCurrentAnalysisId() == null) {
            throw new ResumeValidationException("Both previousAnalysisId and currentAnalysisId are required.",
                    HttpStatus.BAD_REQUEST, "INVALID_COMPARISON_REQUEST");
        }
        return ResponseEntity.ok(resumeAnalysisService.compareAnalyses(
                request.getPreviousAnalysisId(), request.getCurrentAnalysisId(), userId));
    }

    @PostMapping("/analysis/rewrite")
    public ResponseEntity<BulletRewriteResponseDto> rewriteBullet(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody BulletRewriteRequestDto request) {
        Integer userId = resolveUserId(userDetails);
        return ResponseEntity.ok(resumeAnalysisService.rewriteBullet(userId, request));
    }

    @ExceptionHandler(ResumeValidationException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(ResumeValidationException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(Map.of(
                        "error", ex.getMessage(),
                        "message", ex.getMessage(),
                        "code", ex.getErrorCode()
                ));
    }

    @ExceptionHandler(org.springframework.dao.DataAccessException.class)
    public ResponseEntity<Map<String, Object>> handleStorageFailure() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("message", "Resume storage is temporarily unavailable.", "code", "STORAGE_UNAVAILABLE"));
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> handleOversizedUpload() {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(Map.of("message", "The resume exceeds the configured file size limit.", "code", "FILE_TOO_LARGE"));
    }

    private Integer resolveUserId(UserDetails userDetails) {
        if (userDetails == null) {
            throw new ResumeValidationException("Authentication required.", HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        }
        String email = userDetails.getUsername();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResumeValidationException(
                        "Authenticated user not found.", HttpStatus.UNAUTHORIZED, "USER_NOT_FOUND"));
        return user.getUserId();
    }
}
