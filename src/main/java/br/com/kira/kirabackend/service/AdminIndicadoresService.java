package br.com.kira.kirabackend.service;

import br.com.kira.kirabackend.domain.enums.StatusAgendamento;
import br.com.kira.kirabackend.dto.response.AdminIndicadoresResponse;
import br.com.kira.kirabackend.exception.RegraDeNegocioException;
import br.com.kira.kirabackend.repository.AdminIndicadoresRepository;
import br.com.kira.kirabackend.repository.AdminIndicadoresRepository.Totais;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.Map;

/** Números gerais da plataforma para o admin: contas, agendamentos, avaliações e verificações em análise. */
@Service
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminIndicadoresService {

    private final AdminIndicadoresRepository repository;

    /** Sem datas, conta tudo. Com uma só, o outro lado do período fica aberto. */
    @Transactional(readOnly = true)
    public AdminIndicadoresResponse gerar(LocalDate dataInicio, LocalDate dataFim) {
        if (dataInicio != null && dataFim != null && dataFim.isBefore(dataInicio)) {
            throw new RegraDeNegocioException("A data de fim deve ser igual ou posterior à data de início");
        }
        LocalDateTime inicio = dataInicio == null ? null : dataInicio.atStartOfDay();
        // A meia-noite seguinte ao último dia fica de fora: ela é do dia seguinte
        LocalDateTime fim = dataFim == null ? null : dataFim.plusDays(1).atStartOfDay();

        Totais totais = repository.totais(inicio, fim);
        Map<StatusAgendamento, Long> porStatus = porStatus(repository.agendamentosPorStatus(inicio, fim));
        long totalAgendamentos = porStatus.values().stream().mapToLong(Long::longValue).sum();

        return new AdminIndicadoresResponse(
                dataInicio,
                dataFim,
                new AdminIndicadoresResponse.Usuarios(totais.clientes(), totais.estudios()),
                porStatus,
                totalAgendamentos,
                totais.avaliacoes(),
                totais.verificacoesEmAnalise());
    }

    // A tela mostra todos os status: o que não tem agendamento no período aparece com zero
    private static Map<StatusAgendamento, Long> porStatus(Map<StatusAgendamento, Long> encontrados) {
        Map<StatusAgendamento, Long> porStatus = new EnumMap<>(StatusAgendamento.class);
        for (StatusAgendamento status : StatusAgendamento.values()) {
            porStatus.put(status, encontrados.getOrDefault(status, 0L));
        }
        return porStatus;
    }
}
