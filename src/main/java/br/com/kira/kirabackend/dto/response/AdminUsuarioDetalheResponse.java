package br.com.kira.kirabackend.dto.response;

import br.com.kira.kirabackend.domain.enums.SituacaoConta;
import br.com.kira.kirabackend.domain.enums.StatusVerificacao;
import br.com.kira.kirabackend.domain.enums.TipoEstabelecimento;
import br.com.kira.kirabackend.domain.enums.TipoUsuario;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Conta vista pelo admin. Só o necessário para atender a pessoa (LGPD): sem senha, data de nascimento,
 * gênero, rua, CEP nem coordenadas, e com o documento sempre mascarado.
 */
public record AdminUsuarioDetalheResponse(
        UUID id,
        String nome,
        String email,
        String telefone,
        TipoUsuario tipo,
        // Só o estúdio tem
        TipoEstabelecimento tipoEstabelecimento,
        boolean ativo,
        SituacaoConta situacao,
        // CPF ou CNPJ mascarado. Nulo para admin e para conta excluída
        String documento,
        String cidade,
        String estado,
        // Status da tentativa mais recente; nulo para quem nunca enviou os documentos
        StatusVerificacao verificacao,
        LocalDateTime dataCriacao,
        Totais totais
) {

    /** Agendamentos em qualquer status e avaliações que a conta fez e recebeu. */
    public record Totais(long agendamentos, long avaliacoesFeitas, long avaliacoesRecebidas) {}
}
