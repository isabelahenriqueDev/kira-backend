package br.com.kira.kirabackend.controller;

import br.com.kira.kirabackend.domain.enums.FiltroVerificacao;
import br.com.kira.kirabackend.domain.enums.TipoUsuario;
import br.com.kira.kirabackend.dto.request.AdminUsuarioFiltro;
import br.com.kira.kirabackend.dto.response.AdminUsuarioDetalheResponse;
import br.com.kira.kirabackend.dto.response.AdminUsuarioResumoResponse;
import br.com.kira.kirabackend.dto.response.PaginaResponse;
import br.com.kira.kirabackend.service.AdminUsuarioService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Consulta das contas pelo admin. Em /api/admin, só ADMIN acessa (SecurityConfig).
 * Bloquear, desbloquear e trocar a senha ficam no AdminContaController, no mesmo caminho.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/admin/usuarios")
public class AdminUsuarioController {

    private final AdminUsuarioService usuarioService;

    @GetMapping
    public ResponseEntity<PaginaResponse<AdminUsuarioResumoResponse>> listar(
            @RequestParam(required = false) String busca,
            @RequestParam(required = false) TipoUsuario tipo,
            @RequestParam(required = false) Boolean ativo,
            @RequestParam(required = false) FiltroVerificacao verificacao,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "20") int tamanho) {
        AdminUsuarioFiltro filtro = new AdminUsuarioFiltro(busca, tipo, ativo, verificacao);
        return ResponseEntity.ok(usuarioService.listar(filtro, pagina, tamanho));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AdminUsuarioDetalheResponse> detalhar(@PathVariable UUID id) {
        return ResponseEntity.ok(usuarioService.detalhar(id));
    }
}
