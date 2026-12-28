package com.myinterview.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public org.springframework.http.ResponseEntity<?> responseStatus(org.springframework.web.server.ResponseStatusException e) {
        return org.springframework.http.ResponseEntity.status(e.getStatusCode())
                .body(Map.of("error", e.getReason() == null ? "请求未完成" : e.getReason()));
    }
    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public org.springframework.http.ResponseEntity<?> uploadTooLarge(Exception e) {
        return org.springframework.http.ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(Map.of("error", "上传文件超过大小限制，请使用 5 MB 以内的 PDF"));
    }
    @ExceptionHandler(IllegalArgumentException.class) public org.springframework.http.ResponseEntity<?> badRequest(Exception e) { return org.springframework.http.ResponseEntity.badRequest().body(Map.of("error", e.getMessage())); }
    @ExceptionHandler(IllegalStateException.class) public org.springframework.http.ResponseEntity<?> conflict(Exception e) { return org.springframework.http.ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage())); }
    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public org.springframework.http.ResponseEntity<?> denied(Exception e) {
        return org.springframework.http.ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
    }
    @ExceptionHandler(MethodArgumentNotValidException.class) public org.springframework.http.ResponseEntity<?> validation(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream().findFirst()
                .map(fieldError -> fieldError.getDefaultMessage() != null ? fieldError.getDefaultMessage() : "参数校验失败")
                .orElse("参数校验失败");
        return org.springframework.http.ResponseEntity.badRequest().body(Map.of("error", message));
    }
    @ExceptionHandler(MissingServletRequestParameterException.class) public org.springframework.http.ResponseEntity<?> missingParameter(MissingServletRequestParameterException e) {
        return org.springframework.http.ResponseEntity.badRequest().body(Map.of("error", "参数校验失败"));
    }
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class) public org.springframework.http.ResponseEntity<?> unreadable(org.springframework.http.converter.HttpMessageNotReadableException e) {
        // A malformed JSON body is a client error; do not let the fallback turn it into a 500.
        return org.springframework.http.ResponseEntity.badRequest().body(Map.of("error", "请求体格式错误"));
    }
    @ExceptionHandler(Exception.class) public org.springframework.http.ResponseEntity<?> internal(Exception e) {
        log.error("unhandled exception", e);
        return org.springframework.http.ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "服务器内部错误"));
    }
}
