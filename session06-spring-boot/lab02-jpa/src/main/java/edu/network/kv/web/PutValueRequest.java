package edu.network.kv.web;

import jakarta.validation.constraints.NotBlank;

/** Body of PUT /kv/{key}:  {"value":"damascus"} */
public record PutValueRequest(@NotBlank String value) {
}
