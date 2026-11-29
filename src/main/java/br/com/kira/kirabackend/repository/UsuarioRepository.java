package br.com.kira.kirabackend.repository;

import br.com.kira.kirabackend.domain.entity.Empresa;
import br.com.kira.kirabackend.domain.entity.Usuario;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository

public interface UsuarioRepository extends JpaRepository<Usuario, UUID> {

    Optional<Usuario> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    @Query("select count(c) > 0 from Cliente c where c.cpf = :cpf")
    boolean existsClienteByCpf(String cpf);

    @Query("select count(e) > 0 from Empresa e where e.cpf = :cpf")
    boolean existsEmpresaByCpf(String cpf);

    @Query("select count(e) > 0 from Empresa e where e.cnpj = :cnpj")
    boolean existsEmpresaByCnpj(String cnpj);

    @Query("select count(e) > 0 from Empresa e where e.id = :id and e.ativo = true")
    boolean existsEmpresaAtivaById(UUID id);

    @Query("select u.id from Usuario u where u.id in :ids and u.ativo = true")
    Set<UUID> findIdsAtivos(Collection<UUID> ids);

    /**
     * Trava a linha da conta até o fim da transação e só depois lê a conta. Duas ações do admin na mesma conta
     * entram uma de cada vez, e a ação que chega junto com a exclusão pela própria pessoa já encontra a conta
     * excluída, em vez de gravar por cima dela os dados de antes.
     */
    default Optional<Usuario> travarParaAcaoDoAdmin(UUID id) {
        return travarLinhaDaConta(id).flatMap(this::findById);
    }

    // SQL nativo de propósito: com @Lock numa consulta de Usuario, o Hibernate lê a conta antes de travar a linha
    // (o Postgres não aceita FOR UPDATE nos LEFT JOIN da herança) e entregaria os dados de antes da espera
    @Query(value = "select id from usuario where id = :id for update", nativeQuery = true)
    Optional<UUID> travarLinhaDaConta(UUID id);

    /**
     * Trava a linha da empresa até o fim da transação (SELECT ... FOR UPDATE). Dois agendamentos
     * da mesma empresa passam a ser processados um depois do outro: o segundo só confere o horário
     * depois que o primeiro gravou, e não pega o mesmo horário.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Empresa e where e.id = :id")
    Optional<Empresa> travarEmpresaParaAgendar(UUID id);
}