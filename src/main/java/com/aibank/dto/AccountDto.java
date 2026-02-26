package com.aibank.dto;

import com.aibank.model.Account;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class AccountDto {

    @NotNull(message = "Account type is required")
    private Account.AccountType accountType;

    private BigDecimal initialDeposit = BigDecimal.ZERO;

    private BigDecimal overdraftLimit = BigDecimal.ZERO;
}