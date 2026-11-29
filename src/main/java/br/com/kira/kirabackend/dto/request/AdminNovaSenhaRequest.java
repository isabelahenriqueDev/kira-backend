package br.com.kira.kirabackend.dto.request;

import br.com.kira.kirabackend.security.SenhaCabeNoBcrypt;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Senha nova que o admin define para a conta de outra pessoa. */
public record AdminNovaSenhaRequest(

        // Mesma regra de senha do cadastro
        @NotBlank(message = "Nova senha é obrigatória")
        @Size(min = 8, message = "Senha deve ter no mínimo 8 caracteres")
        @SenhaCabeNoBcrypt
        String novaSenha
) {

    // O toString gerado pelo record mostraria a senha se este objeto fosse parar num log
    @Override
    public String toString() {
        return "AdminNovaSenhaRequest[novaSenha=***]";
    }
}
