package br.com.kira.kirabackend.controller;

import br.com.kira.kirabackend.domain.entity.Usuario;
import br.com.kira.kirabackend.domain.enums.StatusAgendamento;
import br.com.kira.kirabackend.dto.response.AdminAgendamentoResponse;
import br.com.kira.kirabackend.dto.response.MensagemResponse;
import br.com.kira.kirabackend.dto.response.PaginaResponse;
import br.com.kira.kirabackend.service.AdminAgendamentoService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Agendamentos do sistema inteiro, para o painel do admin. Em /api/admin, só ADMIN acessa (SecurityConfig). */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/admin/agendamentos")
public class AdminAgendamentoController {

    private final AdminAgendamentoService service;

    @GetMapping
    public ResponseEntity<PaginaResponse<AdminAgendamentoResponse>> listar(
            @RequestParam(required = false) StatusAgendamento status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) UUID usuarioId,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "20") int tamanho) {
        return ResponseEntity.ok(service.listar(status, dataInicio, dataFim, usuarioId, pagina, tamanho));
    }

    // A conversa só abre a partir de um agendamento: não há busca nem lista de mensagens do sistema inteiro
    @GetMapping("/{id}/mensagens")
    public ResponseEntity<List<MensagemResponse>> listarMensagens(
            @PathVariable UUID id,
            @AuthenticationPrincipal Usuario admin) {
        return ResponseEntity.ok(service.listarMensagens(id, admin.getId()));
    }
}
