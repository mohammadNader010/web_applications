package edu.network.bank.transfer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

/** Validated body of POST /transfers. Amounts use integral currency units. */
public record TransferRequest(@NotBlank String from, @NotBlank String to, @Positive long amount) {
}
