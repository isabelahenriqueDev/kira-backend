package br.com.kira.kirabackend.config;

import br.com.kira.kirabackend.security.SenhaCabeNoBcrypt;
import br.com.kira.kirabackend.util.MascaraEmail;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dados da conta de admin criada na subida (kira.admin no application.yml), vindos de KIRA_ADMIN_EMAIL,
 * KIRA_ADMIN_NOME e KIRA_ADMIN_SENHA. As regras são as do cadastro público, mais o tamanho da coluna do
 * e-mail, com a mensagem apontando a variável a corrigir.
 *
 * Sem @Validated de propósito: quem confere as regras é o CriacaoAdminInicial. Conferidas na leitura, um
 * valor inválido impediria a API de subir, e o erro do Spring mostra o valor recusado, que pode ser a senha.
 * Lidas por aqui, e não por @Value: o @Value trata "#{...}" dentro da senha como expressão (e grava outra
 * senha) e não deixa a API subir quando a senha tem "${...}".
 */
@ConfigurationProperties(prefix = "kira.admin")
public record AdminInicialPropriedades(

        @Email(message = AdminInicialPropriedades.VARIAVEL_EMAIL + " não é um e-mail válido")
        @Size(max = 150, message = AdminInicialPropriedades.VARIAVEL_EMAIL + " deve ter no máximo 150 caracteres")
        String email,

        @Size(max = 150, message = AdminInicialPropriedades.VARIAVEL_NOME + " deve ter no máximo 150 caracteres")
        String nome,

        @Size(min = 8, message = AdminInicialPropriedades.VARIAVEL_SENHA + " deve ter no mínimo 8 caracteres")
        @SenhaCabeNoBcrypt(message = AdminInicialPropriedades.VARIAVEL_SENHA
                + " deve ter no máximo 72 caracteres (letras com acento contam como 2)")
        String senha) {

    static final String VARIAVEL_EMAIL = "KIRA_ADMIN_EMAIL";
    static final String VARIAVEL_NOME = "KIRA_ADMIN_NOME";
    static final String VARIAVEL_SENHA = "KIRA_ADMIN_SENHA";

    /** Nenhuma das três tem valor, que é o padrão: a API sobe sem criar admin. */
    boolean semNenhumValor() {
        return !StringUtils.hasText(email) && !StringUtils.hasText(nome) && !StringUtils.hasText(senha);
    }

    /** Nomes das variáveis vazias ou só com espaços, para o aviso dizer o que falta sem mostrar valor nenhum. */
    List<String> variaveisSemValor() {
        List<String> semValor = new ArrayList<>();
        if (!StringUtils.hasText(email)) {
            semValor.add(VARIAVEL_EMAIL);
        }
        if (!StringUtils.hasText(nome)) {
            semValor.add(VARIAVEL_NOME);
        }
        if (!StringUtils.hasText(senha)) {
            semValor.add(VARIAVEL_SENHA);
        }
        return semValor;
    }

    /**
     * E-mail como o cadastro grava (sem espaços nas pontas e em minúsculas) e nome sem espaços nas pontas.
     * A senha fica exatamente como veio: um espaço nela faz parte da senha, como no cadastro.
     */
    AdminInicialPropriedades normalizadas() {
        return new AdminInicialPropriedades(
                email == null ? null : email.trim().toLowerCase(Locale.ROOT),
                nome == null ? null : nome.trim(),
                senha);
    }

    // O toString padrão de um record mostraria a senha e o e-mail inteiro se este objeto fosse parar num log
    @Override
    public String toString() {
        return "AdminInicialPropriedades[email=" + MascaraEmail.mascarar(email) + "]";
    }
}
