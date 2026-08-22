package com.myinterview.service;

import com.myinterview.integration.OssStorageService;
import com.myinterview.repository.ResumeMapper;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Text-PDF resume extraction and storage.
 *
 * <p>Demo mode intentionally remains self-contained.  With
 * {@code APP_DEMO_MODE=false}, all resume metadata and extracted text are
 * persisted through MyBatis, while the optional original PDF is kept in OSS.</p>
 */
@Service
public class ResumeService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ResumeService.class);
    public record Resume(Long id, Long userId, String fileName, String text, String objectKey) {}
    private final Map<Long, Resume> demoData = new ConcurrentHashMap<>();
    private final AtomicLong demoIds = new AtomicLong();
    private final OssStorageService oss;
    private final ResumeMapper mapper;
    private final boolean demoMode;

    public ResumeService(OssStorageService oss,
                         ResumeMapper mapper,
                         @Value("${app.demo-mode:true}") boolean demoMode) {
        this.oss = oss;
        this.mapper = mapper;
        this.demoMode = demoMode;
    }

    public Resume upload(Long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("resume PDF is required");
        String name = file.getOriginalFilename() == null ? "resume.pdf" : file.getOriginalFilename();
        if (!name.toLowerCase().endsWith(".pdf") && !"application/pdf".equalsIgnoreCase(file.getContentType())) throw new IllegalArgumentException("only PDF resumes are supported");
        String text = extractText(file);

        if (demoMode) return uploadDemo(userId, file, name, text);
        return uploadPersistent(userId, file, name, text);
    }

    public Resume get(Long userId, Long id) {
        if (demoMode) {
            Resume resume = demoData.get(id);
            if (resume == null || !resume.userId().equals(userId)) throw new IllegalArgumentException("resume not found");
            return resume;
        }
        ResumeMapper.ResumeRow row = mapper.findOwned(id, userId);
        if (row == null) throw new IllegalArgumentException("resume not found");
        return toResume(row);
    }

    public void delete(Long userId, Long id) {
        Resume resume = get(userId, id);
        // Delete the external file first.  If this fails, keep database metadata
        // so the user can retry instead of silently leaving an orphaned PDF.
        if (resume.objectKey() != null) oss.delete(resume.objectKey());
        if (demoMode) {
            demoData.remove(id);
            return;
        }
        if (mapper.deleteOwned(id, userId) == 0) throw new IllegalArgumentException("resume not found");
    }

    private String extractText(MultipartFile file) {
        try (PDDocument doc = PDDocument.load(file.getInputStream())) {
            String text = new PDFTextStripper().getText(doc).trim();
            if (text.isBlank()) throw new IllegalArgumentException("scanned/image PDF is not supported; upload a text PDF");
            return text;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (IOException e) {
            throw new IllegalArgumentException("unable to parse PDF resume", e);
        }
    }

    private Resume uploadDemo(Long userId, MultipartFile file, String name, String text) {
        Long id = demoIds.incrementAndGet();
        String objectKey = uploadToOssIfConfigured(userId, file);
        Resume resume = new Resume(id, userId, name, text, objectKey);
        demoData.put(id, resume);
        return resume;
    }

    private Resume uploadPersistent(Long userId, MultipartFile file, String name, String text) {
        String objectKey = uploadToOssIfConfigured(userId, file);
        var row = new ResumeMapper.ResumeRow();
        row.setUserId(userId);
        row.setFileName(name);
        row.setExtractedText(text);
        // The compose schema historically marked this column NOT NULL.  An
        // empty value is storage-neutral and maps back to null in the API when
        // OSS is intentionally not configured.
        row.setObjectKey(objectKey == null ? "" : objectKey);
        row.setCreatedAt(Instant.now());
        try {
            mapper.insert(row);
        } catch (RuntimeException e) {
            deleteOssAfterFailedInsert(objectKey);
            throw e;
        }
        return toResume(row);
    }

    private String uploadToOssIfConfigured(Long userId, MultipartFile file) {
        if (!oss.configured()) return null;
        String objectKey = "resumes/" + userId + "/" + UUID.randomUUID() + ".pdf";
        try {
            oss.put(objectKey, file.getInputStream(), file.getSize(), "application/pdf");
            return objectKey;
        } catch (IOException e) {
            throw new IllegalStateException("unable to read resume for OSS upload", e);
        }
    }

    private void deleteOssAfterFailedInsert(String objectKey) {
        if (objectKey == null) return;
        try {
            oss.delete(objectKey);
        } catch (RuntimeException error) {
            // Preserve the database error as the actionable failure.  Operators
            // can find a rare orphan by its resumes/{userId}/ UUID prefix.
            log.warn("failed to clean up orphaned OSS object after failed resume insert: {}", objectKey, error);
        }
    }

    private Resume toResume(ResumeMapper.ResumeRow row) {
        String objectKey = row.getObjectKey();
        return new Resume(row.getId(), row.getUserId(), row.getFileName(), row.getExtractedText(),
                objectKey == null || objectKey.isBlank() ? null : objectKey);
    }
}
