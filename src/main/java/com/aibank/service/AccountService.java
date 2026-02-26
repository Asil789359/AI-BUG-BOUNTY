package com.aibank.service;

import com.aibank.dto.AccountDto;
import com.aibank.model.Account;
import com.aibank.model.User;
import com.aibank.repository.AccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class AccountService {

    private final AccountRepository accountRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    @Transactional
    public Account createAccount(User user, AccountDto accountDto) {
        String accountNumber = generateAccountNumber();
        
        while (accountRepository.existsByAccountNumber(accountNumber)) {
            accountNumber = generateAccountNumber();
        }

        Account account = Account.builder()
                .accountNumber(accountNumber)
                .accountType(accountDto.getAccountType())
                .balance(accountDto.getInitialDeposit())
                .availableBalance(accountDto.getInitialDeposit())
                .status(Account.AccountStatus.ACTIVE)
                .overdraftLimit(accountDto.getOverdraftLimit())
                .user(user)
                .build();

        // Set interest rate based on account type
        switch (accountDto.getAccountType()) {
            case SAVINGS -> account.setInterestRate(new BigDecimal("0.0250"));
            case CHECKING -> account.setInterestRate(new BigDecimal("0.0100"));
            case CREDIT -> account.setInterestRate(new BigDecimal("0.1899"));
            default -> account.setInterestRate(BigDecimal.ZERO);
        }

        Account savedAccount = accountRepository.save(account);
        log.info("Account created successfully: {} for user: {}", 
                savedAccount.getAccountNumber(), user.getUsername());
        return savedAccount;
    }

    public List<Account> getAccountsByUser(User user) {
        return accountRepository.findByUser(user);
    }

    public List<Account> getActiveAccountsByUserId(Long userId) {
        return accountRepository.findActiveAccountsByUserId(userId);
    }

    public Optional<Account> getAccountByNumber(String accountNumber) {
        return accountRepository.findByAccountNumber(accountNumber);
    }

    public BigDecimal getTotalBalanceByUserId(Long userId) {
        BigDecimal totalBalance = accountRepository.getTotalBalanceByUserId(userId);
        return totalBalance != null ? totalBalance : BigDecimal.ZERO;
    }

    @Transactional
    public void updateBalance(Long accountId, BigDecimal newBalance) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new RuntimeException("Account not found"));
        
        account.setBalance(newBalance);
        account.setAvailableBalance(newBalance.subtract(account.getOverdraftLimit()));
        accountRepository.save(account);
    }

    @Transactional
    public void suspendAccount(Long accountId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new RuntimeException("Account not found"));
        
        account.setStatus(Account.AccountStatus.SUSPENDED);
        accountRepository.save(account);
        log.warn("Account suspended: {}", account.getAccountNumber());
    }

    @Transactional
    public void activateAccount(Long accountId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new RuntimeException("Account not found"));
        
        account.setStatus(Account.AccountStatus.ACTIVE);
        accountRepository.save(account);
        log.info("Account activated: {}", account.getAccountNumber());
    }

    private String generateAccountNumber() {
        // Generate a 12-digit account number
        StringBuilder accountNumber = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            accountNumber.append(secureRandom.nextInt(10));
        }
        return accountNumber.toString();
    }
}