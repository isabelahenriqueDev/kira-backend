package br.com.kira.kirabackend.dto.request;

import br.com.kira.kirabackend.domain.enums.Genero;
import br.com.kira.kirabackend.security.SenhaCabeNoBcrypt;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record ClienteRegistroRequest (

    @NotBlank(message = "Nome é obrigatório")
    @Size(max = 150, message = "Nome deve ter no máximo 150 caracteres")
    String nome,

    @NotBlank(message = "Email é obrigatório")
    @Email(message = "Email inválido")
    String email,

    @NotBlank(message = "Senha é obrigatória")
    @Size(min = 8, message = "Senha deve ter no mínimo 8 caracteres")
    @SenhaCabeNoBcrypt
    String senha,

    @NotBlank(message = "Telefone é obrigatório")
    String telefone,

    @NotBlank(message = "CPF é obrigatório")
    @CpfValido
    String cpf,

    @NotNull(message = "Data de nascimento é obrigatória")
    @MaiorDeIdade
    LocalDate dataNascimento,

    @NotNull(message = "Gênero é obrigatório")
    Genero genero,

    @Valid
    EnderecoRequest endereco,

    Double latitude,

    Double longitude
) {}