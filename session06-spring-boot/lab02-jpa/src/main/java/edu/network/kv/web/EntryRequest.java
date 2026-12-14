package edu.network.kv.web;

import jakarta.validation.constraints.NotBlank;

/** One entry of a batch:  {"key":"city","value":"damascus"} */
public record EntryRequest(@NotBlank String key, @NotBlank String value) {
}
