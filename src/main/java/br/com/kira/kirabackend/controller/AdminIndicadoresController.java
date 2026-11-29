package br.com.kira.kirabackend.controller;

import br.com.kira.kirabackend.dto.response.AdminIndicadoresResponse;
import br.com.kira.kirabackend.service.AdminIndicadoresService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/** Números gerais da plataforma. Em /api/admin, só ADMIN acessa (SecurityConfig). */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/admin/indicadores")
public class AdminIndicadoresController {

    private final AdminIndicadoresService indicadoresService;

    @GetMapping
    public ResponseEntity<AdminIndicadoresResponse> gerar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim) {
        return ResponseEntity.ok(indicadoresService.gerar(dataInicio, dataFim));
    }
}
