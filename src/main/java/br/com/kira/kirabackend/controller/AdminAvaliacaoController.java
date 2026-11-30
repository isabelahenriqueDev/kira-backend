package br.com.kira.kirabackend.controller;

import br.com.kira.kirabackend.domain.enums.TipoAvaliador;
import br.com.kira.kirabackend.dto.response.AdminAvaliacaoResponse;
import br.com.kira.kirabackend.dto.response.PaginaResponse;
import br.com.kira.kirabackend.service.AdminAvaliacaoService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

/** Avaliações do sistema inteiro, para o painel do admin. Em /api/admin, só ADMIN acessa (SecurityConfig). */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/admin/avaliacoes")
public class AdminAvaliacaoController {

    private final AdminAvaliacaoService service;

    @GetMapping
    public ResponseEntity<PaginaResponse<AdminAvaliacaoResponse>> listar(
            @RequestParam(required = false) TipoAvaliador tipoAvaliador,
            @RequestParam(required = false) Integer nota,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) UUID usuarioId,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "20") int tamanho) {
        return ResponseEntity.ok(
                service.listar(tipoAvaliador, nota, dataInicio, dataFim, usuarioId, pagina, tamanho));
    }
}
