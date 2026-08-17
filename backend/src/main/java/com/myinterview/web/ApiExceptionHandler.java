package com.myinterview.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(IllegalArgumentException.class) public org.springframework.http.ResponseEntity<?> badRequest(Exception e) { return org.springframework.http.ResponseEntity.badRequest().body(Map.of("error", e.getMessage())); }
    @ExceptionHandler(IllegalStateException.class) public org.springframework.http.ResponseEntity<?> conflict(Exception e) { return org.springframework.http.ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage())); }
}
