package br.com.kira.kirabackend.controller;

import br.com.kira.kirabackend.domain.entity.Usuario;
import br.com.kira.kirabackend.dto.request.AdminNovaSenhaRequest;
import br.com.kira.kirabackend.service.AdminContaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Bloqueio, desbloqueio e troca de senha de uma conta pelo admin. Em /api/admin, só ADMIN acessa (SecurityConfig). */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/admin/usuarios")
public class AdminContaController {

    private final AdminContaService contaService;

    @PatchMapping("/{id}/bloquear")
    public ResponseEntity<Void> bloquear(@PathVariable UUID id, @AuthenticationPrincipal Usuario admin) {
        contaService.bloquear(id, admin);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/desbloquear")
    public ResponseEntity<Void> desbloquear(@PathVariable UUID id, @AuthenticationPrincipal Usuario admin) {
        contaService.desbloquear(id, admin);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/senha")
    public ResponseEntity<Void> trocarSenha(
            @PathVariable UUID id,
            @RequestBody @Valid AdminNovaSenhaRequest request,
            @AuthenticationPrincipal Usuario admin) {
        contaService.trocarSenha(id, request, admin);
        return ResponseEntity.noContent().build();
    }
}
