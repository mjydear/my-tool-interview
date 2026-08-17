package com.myinterview.web;

import com.myinterview.service.ResumeService;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/resumes")
public class ResumeController {
    private final ResumeService resumes;
    public ResumeController(ResumeService resumes) { this.resumes = resumes; }
    private Long uid(Authentication a) { return (Long) a.getPrincipal(); }
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResumeService.Resume upload(Authentication a, @RequestPart("file") MultipartFile file) { return resumes.upload(uid(a), file); }
    @GetMapping("/{id}") public ResumeService.Resume get(Authentication a, @PathVariable Long id) { return resumes.get(uid(a), id); }
    @DeleteMapping("/{id}") public java.util.Map<String, Boolean> delete(Authentication a, @PathVariable Long id) { resumes.delete(uid(a), id); return java.util.Map.of("success", true); }
}
