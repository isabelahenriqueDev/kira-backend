package br.com.kira.kirabackend.config;

import br.com.kira.kirabackend.domain.entity.Admin;
import br.com.kira.kirabackend.domain.entity.Usuario;
import br.com.kira.kirabackend.repository.UsuarioRepository;
import br.com.kira.kirabackend.util.MascaraEmail;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * Cria a conta de admin na subida da API, se ainda não existir, com KIRA_ADMIN_EMAIL, KIRA_ADMIN_NOME e
 * KIRA_ADMIN_SENHA. É o único jeito de criar um admin: não existe cadastro público desse tipo de conta.
 *
 * Configuração errada não impede a API de subir: a conta não é criada e o log diz qual variável corrigir,
 * sem mostrar valor nenhum. A conta que já existe não é alterada: mudar KIRA_ADMIN_SENHA depois não troca
 * a senha dela.
 */
@RequiredArgsConstructor
@Component
@EnableConfigurationProperties(AdminInicialPropriedades.class)
public class CriacaoAdminInicial implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CriacaoAdminInicial.class);

    private final AdminInicialPropriedades propriedades;
    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final Validator validator;

    // Sem @Transactional: o save já grava na transação dele, e assim a recusa do banco pode ser tratada aqui
    @Override
    public void run(ApplicationArguments args) {
        if (propriedades.semNenhumValor()) {
            return;
        }
        List<String> semValor = propriedades.variaveisSemValor();
        if (!semValor.isEmpty()) {
            String faltando = String.join(", ", semValor);
            log.warn("Conta de admin não criada: falta definir {}", faltando);
            return;
        }

        AdminInicialPropriedades conta = propriedades.normalizadas();
        Set<ConstraintViolation<AdminInicialPropriedades>> problemas = validator.validate(conta);
        if (!problemas.isEmpty()) {
            // Só a mensagem fixa de cada regra: a violação em si carrega o valor recusado, que pode ser a senha
            problemas.stream().map(ConstraintViolation::getMessage).sorted()
                    .forEach(problema -> log.warn("Conta de admin não criada: {}", problema));
            return;
        }

        String emailMascarado = MascaraEmail.mascarar(conta.email());
        Usuario existente = usuarioRepository.findByEmailIgnoreCase(conta.email()).orElse(null);
        if (existente == null) {
            criar(conta, emailMascarado);
        } else if (existente instanceof Admin) {
            log.info("Conta de admin já existe ({}): nada foi alterado", emailMascarado);
        } else {
            log.warn("Conta de admin não criada: o e-mail {} já é de uma conta que não é de admin. "
                    + "Use outro e-mail em {}", emailMascarado, AdminInicialPropriedades.VARIAVEL_EMAIL);
        }
    }

    private void criar(AdminInicialPropriedades conta, String emailMascarado) {
        Admin admin = new Admin();
        admin.setNome(conta.nome());
        admin.setEmail(conta.email());
        admin.setSenhaHash(passwordEncoder.encode(conta.senha()));
        try {
            usuarioRepository.save(admin);
        } catch (DataIntegrityViolationException e) {
            // Duas instâncias da API subindo juntas: a outra gravou primeiro e o e-mail único do banco recusou
            // esta. A mensagem do erro não entra no aviso porque traz o e-mail inteiro
            log.warn("Conta de admin não criada: o banco recusou a gravação de {}. "
                    + "Outra instância da API pode ter criado a conta agora mesmo", emailMascarado);
            return;
        }
        log.info("Conta de admin criada: {}", emailMascarado);
    }
}
