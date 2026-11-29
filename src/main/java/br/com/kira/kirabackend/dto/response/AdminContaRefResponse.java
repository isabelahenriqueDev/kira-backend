package br.com.kira.kirabackend.dto.response;

import java.util.UUID;

/** A conta citada numa linha do painel do admin: só o id, para abrir o detalhe, e o nome. */
public record AdminContaRefResponse(UUID id, String nome) {}
