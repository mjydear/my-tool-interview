package com.myinterview.web;

import com.myinterview.domain.Models;
import com.myinterview.service.ProgressService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/progress")
public class ProgressController {
    private final ProgressService service;
    public ProgressController(ProgressService service) { this.service = service; }
    private Long uid(Authentication a) { return (Long) a.getPrincipal(); }
    @GetMapping public List<Models.Progress> list(Authentication a) { return service.list(uid(a)); }
    @GetMapping("/{technology}") public Models.Progress get(Authentication a, @PathVariable String technology) { return service.get(uid(a), technology); }
    public record UpdateRequest(int delta, String weakPoints) {}
    @PostMapping("/{technology}") public Models.Progress update(Authentication a, @PathVariable String technology, @RequestBody UpdateRequest r) { return service.update(uid(a), technology, r.delta(), r.weakPoints()); }
}
