package br.com.kira.kirabackend.service;

import br.com.kira.kirabackend.domain.entity.DisponibilidadeEstudio;
import br.com.kira.kirabackend.domain.entity.Empresa;
import br.com.kira.kirabackend.domain.entity.Endereco;
import br.com.kira.kirabackend.domain.entity.Funcionaria;
import br.com.kira.kirabackend.domain.entity.Servico;
import br.com.kira.kirabackend.domain.enums.CategoriaServico;
import br.com.kira.kirabackend.domain.enums.TipoAvaliador;
import br.com.kira.kirabackend.dto.response.AdminEstudioResponse;
import br.com.kira.kirabackend.exception.RecursoNaoEncontradoException;
import br.com.kira.kirabackend.repository.AvaliacaoRepository;
import br.com.kira.kirabackend.repository.DisponibilidadeEstudioRepository;
import br.com.kira.kirabackend.repository.FotoPortfolioRepository;
import br.com.kira.kirabackend.repository.FuncionariaRepository;
import br.com.kira.kirabackend.repository.ServicoRepository;
import br.com.kira.kirabackend.repository.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** O que é próprio de um estúdio, para o painel do admin. Só leitura. */
@Service
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Transactional(readOnly = true)
public class AdminEstudioService {

    private static final Locale PORTUGUES = Locale.forLanguageTag("pt-BR");

    private final UsuarioRepository usuarioRepository;
    private final ServicoRepository servicoRepository;
    private final FuncionariaRepository funcionariaRepository;
    private final DisponibilidadeEstudioRepository disponibilidadeRepository;
    private final AvaliacaoRepository avaliacaoRepository;
    private final FotoPortfolioRepository fotoPortfolioRepository;

    /**
     * Estúdio bloqueado ou excluído também responde, ao contrário da vitrine: o admin vê o que restou da conta
     * (na excluída, os serviços e as funcionárias desativados).
     */
    public AdminEstudioResponse buscar(UUID id) {
        Empresa empresa = usuarioRepository.findById(id)
                .filter(Empresa.class::isInstance)
                .map(Empresa.class::cast)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Estúdio não encontrado"));
        Endereco endereco = empresa.getEndereco();

        return new AdminEstudioResponse(
                empresa.getId(),
                empresa.getNome(),
                empresa.getTipoEstabelecimento(),
                empresa.getDescricao(),
                empresa.getEspecialidades(),
                endereco == null ? null : endereco.getCidade(),
                endereco == null ? null : endereco.getEstado(),
                // Nota e total só das avaliações feitas por clientes, como na vitrine
                avaliacaoRepository.calcularMediaAvaliacaoEmpresa(id),
                avaliacaoRepository.countByEmpresaIdAndTipoAvaliador(id, TipoAvaliador.CLIENTE),
                fotoPortfolioRepository.countByEmpresaId(id),
                servicos(id),
                funcionarias(id),
                horarios(id));
    }

    private List<AdminEstudioResponse.Servico> servicos(UUID empresaId) {
        return servicoRepository.findByEmpresaId(empresaId).stream()
                .sorted(Comparator.comparing(Servico::getNome, alfabeto()).thenComparing(Servico::getId))
                .map(servico -> new AdminEstudioResponse.Servico(
                        servico.getId(),
                        servico.getNome(),
                        CategoriaServico.escolhidaOuPeloNome(servico.getCategoria(), servico.getNome()),
                        servico.getPreco(),
                        servico.getDuracaoMinutos(),
                        servico.getAtivo()))
                .toList();
    }

    private List<AdminEstudioResponse.Funcionaria> funcionarias(UUID empresaId) {
        return funcionariaRepository.findByEmpresaId(empresaId).stream()
                .sorted(Comparator.comparing(Funcionaria::getNome, alfabeto()).thenComparing(Funcionaria::getId))
                .map(funcionaria -> new AdminEstudioResponse.Funcionaria(
                        funcionaria.getId(), funcionaria.getNome(), funcionaria.getAtivo()))
                .toList();
    }

    // Na ordem do enum, de domingo a sábado, como a rota de disponibilidade do estúdio
    private List<AdminEstudioResponse.Horario> horarios(UUID empresaId) {
        return disponibilidadeRepository.findByEmpresaId(empresaId).stream()
                .sorted(Comparator.comparing(DisponibilidadeEstudio::getDiaSemana))
                .map(horario -> new AdminEstudioResponse.Horario(
                        horario.getDiaSemana(), horario.getHoraInicio(), horario.getHoraFim()))
                .toList();
    }

    /**
     * Ordem do alfabeto em português: "Ágata" vem antes de "Bia", e maiúscula ou minúscula não muda a posição.
     * Um por chamada: o Collator é mutável, então não fica num campo estático.
     */
    private static Collator alfabeto() {
        return Collator.getInstance(PORTUGUES);
    }
}
