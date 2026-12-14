package edu.network.kv.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/** Body of POST /kv/batch:  {"entries":[{"key":"a","value":"1"}, ...]} */
public record BatchRequest(@NotEmpty List<@Valid EntryRequest> entries) {
}
