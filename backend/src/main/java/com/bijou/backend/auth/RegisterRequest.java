package com.bijou.backend.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record RegisterRequest(
    @NotBlank @Email
    String email,
    @NotBlank
    String password,
    @NotBlank
    String firstName,
    @NotBlank
    String lastName,
    // Address + phone are optional at sign-up. They are collected at checkout
    // instead, where they become required if still missing. Canada only, so there
    // is no country field; state is the province code.
    String addressLine1,
    String addressLine2,
    String city,
    String state,
    String postalCode,
    String phoneNumber,
    @NotBlank
    String language
) {}
