package br.com.kira.kirabackend.domain.entity;

import br.com.kira.kirabackend.util.KiraTimeZone;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "usuario")
@Inheritance(strategy = InheritanceType.JOINED)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public abstract class Usuario implements UserDetails {

    private static final String ROLE_USER = "ROLE_USER";

    /** Começo do e-mail que a conta excluída recebe (ExclusaoContaService), seguido do id dela. */
    public static final String PREFIXO_EMAIL_CONTA_EXCLUIDA = "conta-excluida-";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false, length = 150)
    private String nome;
    @Column(nullable = false, unique = true, length = 150)
    private String email;
    @Column(name = "senha_hash", nullable = false)
    private String senhaHash;
    @Column(length = 20)
    private String telefone;
    @Column(name = "foto_url")
    private String fotoUrl;
    @Column(nullable = false)
    private Boolean ativo = true;
    @Column(name = "data_criacao", nullable = false, updatable = false)
    private LocalDateTime dataCriacao;
    // Quando a senha foi redefinida, em segundos inteiros (como o "iat" do JWT). Nula se nunca mudou
    @Column(name = "senha_alterada_em")
    private LocalDateTime senhaAlteradaEm;
    // Sobe a cada gravação da conta. Quem leu a conta antes de outra gravação (a edição do perfil que ainda
    // esperava o endereço, por exemplo) é recusado ao gravar, em vez de levar junto o ativo e a senha de antes
    // e desfazer um bloqueio, uma troca de senha ou a exclusão. O padrão 0 serve às contas que já existem
    @Version
    @Column(nullable = false, columnDefinition = "bigint not null default 0")
    private long versao;

    /**
     * Token emitido antes da última troca de senha: a sessão dele foi encerrada.
     * Um token emitido no mesmo segundo da troca continua valendo (o JWT não guarda frações de segundo).
     */
    public boolean tokenAnteriorATrocaDeSenha(Instant emitidoEm) {
        return senhaAlteradaEm != null
                && emitidoEm.isBefore(senhaAlteradaEm.atZone(KiraTimeZone.DEFAULT).toInstant());
    }

    /**
     * Conta excluída a pedido da própria pessoa (LGPD): os dados foram anonimizados e ela não volta a valer.
     * A conta bloqueada também fica com ativo = false, mas mantém o e-mail de verdade. O e-mail da excluída
     * não tem "@", então nenhum cadastro consegue imitá-lo.
     */
    public boolean foiExcluida() {
        return email != null && email.startsWith(PREFIXO_EMAIL_CONTA_EXCLUIDA) && !email.contains("@");
    }

    @PrePersist
    protected void aoPersistir() {
        this.dataCriacao = LocalDateTime.now(KiraTimeZone.DEFAULT);
        if (this.ativo == null) {
            this.ativo = true;
        }
    }
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        String tipo = this.getClass().getSimpleName().toUpperCase();
        return switch (tipo) {
            case "ADMIN" -> List.of(
                    new SimpleGrantedAuthority("ROLE_ADMIN"),
                    new SimpleGrantedAuthority(ROLE_USER)
            );
            case "EMPRESA" -> List.of(
                    new SimpleGrantedAuthority("ROLE_EMPRESA"),
                    new SimpleGrantedAuthority(ROLE_USER)
            );
            default -> List.of(new SimpleGrantedAuthority(ROLE_USER));
        };
    }
    @Override
    public String getPassword() {
        return senhaHash;
    }
    @Override
    public String getUsername() {
        return email;
    }
    @Override
    public boolean isAccountNonExpired() {
        return true;
    }
    @Override
    public boolean isAccountNonLocked() {
        return true;
    }
    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }
    @Override
    public boolean isEnabled() {
        return ativo != null && ativo;
    }
}