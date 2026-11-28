package com.example.tutorconnect.dto;

/** A tutor in the public catalog; `bio` is a short introduction and may be null. */
public record ProviderDto(long providerId, String name, String bio) {}
