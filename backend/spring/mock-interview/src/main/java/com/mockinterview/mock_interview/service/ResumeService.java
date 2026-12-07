package com.mockinterview.mock_interview.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import com.mockinterview.mock_interview.dto.resume.ResumeDto;
import com.mockinterview.mock_interview.entity.Resume;
import com.mockinterview.mock_interview.repository.ResumeRepository;
import com.mockinterview.mock_interview.service.ats.ResumeParserService;
import com.mockinterview.mock_interview.service.ats.ResumeValidationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class ResumeService {

    private final Cloudinary cloudinary;
    private final ResumeRepository resumeRepository;
    private final ResumeParserService resumeParserService;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    @Value("${resume.max.file-size-mb:5}")
    private int maxFileSizeMb;

    public ResumeService(
            Cloudinary cloudinary,
            ResumeRepository resumeRepository,
            ResumeParserService resumeParserService) {
        this.cloudinary = cloudinary;
        this.resumeRepository = resumeRepository;
        this.resumeParserService = resumeParserService;
    }

    public ResumeDto uploadResume(Integer userId, MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new ResumeValidationException("Please select a resume file.", HttpStatus.BAD_REQUEST, "EMPTY_FILE");
        }

        String fileName = file.getOriginalFilename();
        if (fileName == null || fileName.isBlank()) {
            throw new ResumeValidationException("Invalid file name.", HttpStatus.BAD_REQUEST, "INVALID_FILE");
        }

        if (file.getSize() > maxBytes()) {
            throw new ResumeValidationException(
                    "File size exceeds the maximum limit of " + maxFileSizeMb + " MB.",
                    HttpStatus.BAD_REQUEST,
                    "FILE_TOO_LARGE"
            );
        }

        String lowerName = fileName.toLowerCase(Locale.ROOT);
        if (!lowerName.endsWith(".pdf") && !lowerName.endsWith(".docx")) {
            throw new ResumeValidationException(
                    "Only PDF and DOCX files are supported for ATS analysis.",
                    HttpStatus.BAD_REQUEST,
                    "UNSUPPORTED_FORMAT"
            );
        }

        byte[] bytes = file.getBytes();
        // Validate actual content and parseability before storing
        var parsed = resumeParserService.parseBytes(bytes, fileName);
        String fileHash = ResumeParserService.sha256Bytes(bytes);

        Map uploadResult = cloudinary.uploader().upload(
                bytes,
                ObjectUtils.asMap(
                        "resource_type", "raw",
                        "type", "authenticated",
                        "folder", "resumes",
                        "public_id", java.util.UUID.randomUUID() + (lowerName.endsWith(".pdf") ? ".pdf" : ".docx")));

        String resumeUrl = uploadResult.get("secure_url").toString();

        Resume resume = new Resume();
        resume.setUserId(userId);
        resume.setResumeUrl(resumeUrl);
        resume.setStoragePublicId(uploadResult.get("public_id").toString());
        resume.setUploadDate(LocalDate.now());
        resume.setFileName(fileName);
        resume.setFileSize((long) bytes.length);
        resume.setContentType(parsed.getDetectedMimeType());
        resume.setResumeHash(fileHash);

        Resume saved = resumeRepository.save(resume);
        return mapToDto(saved);
    }

    public ResumeDto getResumeByUserId(Integer userId) {
        return resumeRepository.findFirstByUserIdOrderByUploadDateDescResumeIdDesc(userId)
                .map(this::mapToDto)
                .orElse(null);
    }

    public List<ResumeDto> getResumesByUserId(Integer userId) {
        return resumeRepository.findAllByUserIdOrderByUploadDateDescResumeIdDesc(userId)
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    public Resume getOwnedResume(Integer resumeId, Integer userId) {
        Resume resume = resumeRepository.findById(resumeId)
                .orElseThrow(() -> new ResumeValidationException(
                        "Resume not found.", HttpStatus.NOT_FOUND, "RESUME_NOT_FOUND"));
        if (!resume.getUserId().equals(userId)) {
            throw new ResumeValidationException(
                    "You are not authorized to access this resume.", HttpStatus.FORBIDDEN, "UNAUTHORIZED_RESUME_ACCESS");
        }
        return resume;
    }

    public byte[] downloadResumeBytes(Resume resume) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(resume.getStoragePublicId() == null ? resume.getResumeUrl()
                            : authenticatedResumeUrl(resume)))
                    .GET()
                    .timeout(Duration.ofSeconds(20))
                    .build();
            HttpResponse<InputStream> response = httpClient.send(req, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream input = response.body()) {
                if (response.statusCode() != 200) {
                    throw new ResumeValidationException("Unable to retrieve stored resume file.",
                            HttpStatus.BAD_GATEWAY, "RESUME_DOWNLOAD_FAILED");
                }
                byte[] bytes = input.readNBytes(Math.toIntExact(maxBytes() + 1));
                if (bytes.length > maxBytes()) {
                    throw new ResumeValidationException("The stored resume exceeds the configured file size limit.",
                            HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE");
                }
                return bytes;
            }
        } catch (ResumeValidationException e) {
            throw e;
        } catch (Exception e) {
            throw new ResumeValidationException(
                    "Failed to retrieve stored resume file.", HttpStatus.BAD_GATEWAY, "RESUME_DOWNLOAD_FAILED");
        }
    }

    private String authenticatedResumeUrl(Resume resume) {
        String storedPath = URI.create(resume.getResumeUrl()).getPath();
        boolean imagePdf = storedPath.contains("/image/authenticated/") && storedPath.endsWith(".pdf");
        var url = cloudinary.url().secure(true).resourceType(imagePdf ? "image" : "raw")
                .type("authenticated").signed(true);
        if (imagePdf) url.format("pdf");
        return url.generate(resume.getStoragePublicId());
    }

    @Transactional
    public void deleteResumeByUserId(Integer userId) {
        resumeRepository.deleteByUserId(userId);
    }

    @Transactional
    public void deleteResumeById(Integer userId, Integer resumeId) {
        Resume resume = getOwnedResume(resumeId, userId);
        resumeRepository.delete(resume);
    }

    private long maxBytes() {
        return (long) maxFileSizeMb * 1024L * 1024L;
    }

    private ResumeDto mapToDto(Resume resume) {
        return new ResumeDto(
                resume.getResumeId(),
                resume.getUserId(),
                null,
                resume.getUploadDate(),
                resume.getFileName(),
                resume.getFileSize(),
                resume.getContentType()
        );
    }
}
