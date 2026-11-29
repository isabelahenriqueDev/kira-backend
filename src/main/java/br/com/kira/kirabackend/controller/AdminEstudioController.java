package br.com.kira.kirabackend.controller;

import br.com.kira.kirabackend.dto.response.AdminEstudioResponse;
import br.com.kira.kirabackend.service.AdminEstudioService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Dados próprios de um estúdio, para o painel do admin. Em /api/admin, só ADMIN acessa (SecurityConfig). */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/admin/estudios")
public class AdminEstudioController {

    private final AdminEstudioService service;

    @GetMapping("/{id}")
    public ResponseEntity<AdminEstudioResponse> buscar(@PathVariable UUID id) {
        return ResponseEntity.ok(service.buscar(id));
    }
}
