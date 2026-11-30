package br.com.kira.kirabackend.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * Tela de teste das rotas de /api/admin: um HTML só, para o time exercitar o admin à mão e pelo Playwright.
 * Não é o front do produto. Só existe com kira.admin.painel-teste.ativo=true; desligada, a rota responde 404.
 */
@RestController
@ConditionalOnProperty(name = "kira.admin.painel-teste.ativo", havingValue = "true")
public class PainelAdminController {

    private static final Logger log = LoggerFactory.getLogger(PainelAdminController.class);

    // Fora de static/: o Spring não serve o arquivo sozinho, só este controller
    private static final String ARQUIVO = "painel-admin/index.html";
    private static final MediaType HTML_UTF8 = new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8);

    private final byte[] pagina;
    private final String politica;

    public PainelAdminController() {
        // O navegador calcula o hash do script sem o \r, e o Git no Windows pode gravar o arquivo com \r\n
        String html = lerArquivo().replace("\r\n", "\n");
        this.pagina = html.getBytes(StandardCharsets.UTF_8);
        this.politica = montarPolitica(html);
        log.warn("Tela de teste do admin ligada em /painel-admin (KIRA_ADMIN_PAINEL_TESTE=true): use só no ambiente local");
    }

    @GetMapping("/painel-admin")
    public ResponseEntity<byte[]> abrir() {
        return ResponseEntity.ok()
                .contentType(HTML_UTF8)
                .cacheControl(CacheControl.noStore())
                .header("Content-Security-Policy", politica)
                .body(pagina);
    }

    /**
     * A página guarda o token de um admin. A política só deixa rodar o script e o estilo que vieram no arquivo
     * (pelo hash) e só deixa a página chamar a própria API: mesmo com um erro nela, um script injetado não roda
     * e o token não tem para onde sair.
     */
    private static String montarPolitica(String html) {
        return String.join("; ",
                "default-src 'none'",
                "connect-src 'self'",
                "script-src " + hashDoBloco(html, "script"),
                "style-src " + hashDoBloco(html, "style"),
                // Só o ícone vazio da aba (data:,), que evita o pedido de /favicon.ico. Não sai nada por ele
                "img-src data:",
                "base-uri 'none'",
                "form-action 'none'",
                "frame-ancestors 'none'");
    }

    private static String hashDoBloco(String html, String tag) {
        String abertura = "<" + tag + ">";
        int inicio = html.indexOf(abertura);
        int fim = html.indexOf("</" + tag + ">");
        // Um bloco só, sem atributos: um segundo ficaria fora da política e o navegador o bloquearia calado
        boolean unico = inicio >= 0 && html.indexOf("<" + tag) == inicio && html.indexOf("<" + tag, inicio + 1) < 0;
        if (!unico || fim < inicio) {
            throw new IllegalStateException("O painel de teste precisa de exatamente um <" + tag + "> sem atributos");
        }
        byte[] conteudo = html.substring(inicio + abertura.length(), fim).getBytes(StandardCharsets.UTF_8);
        return "'sha256-" + Base64.getEncoder().encodeToString(sha256(conteudo)) + "'";
    }

    private static byte[] sha256(byte[] dados) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(dados);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível", e);
        }
    }

    private static String lerArquivo() {
        try {
            return new ClassPathResource(ARQUIVO).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível ler " + ARQUIVO, e);
        }
    }
}
