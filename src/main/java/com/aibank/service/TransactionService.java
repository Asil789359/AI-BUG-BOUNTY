package com.aibank.service;

import com.aibank.ai.FraudDetectionService;
import com.aibank.dto.TransactionDto;
import com.aibank.model.Account;
import com.aibank.model.Transaction;
import com.aibank.model.User;
import com.aibank.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class TransactionService {

    private final TransactionRepository transactionRepository;
    private final AccountService accountService;
    private final FraudDetectionService fraudDetectionService;

    @Value("${app.banking.daily-transfer-limit}")
    private BigDecimal dailyTransferLimit;

    @Value("${app.banking.monthly-transfer-limit}")
    private BigDecimal monthlyTransferLimit;

    @Transactional
    public Transaction processTransaction(TransactionDto transactionDto, User user) {
        // Validate accounts
        Account fromAccount = accountService.getAccountByNumber(transactionDto.getFromAccountNumber())
                .orElseThrow(() -> new RuntimeException("From account not found"));
        
        Account toAccount = accountService.getAccountByNumber(transactionDto.getToAccountNumber())
                .orElseThrow(() -> new RuntimeException("To account not found"));

        // Verify user owns the from account
        if (!fromAccount.getUser().getId().equals(user.getId())) {
            throw new RuntimeException("Unauthorized access to account");
        }

        // Check account status
        if (fromAccount.getStatus() != Account.AccountStatus.ACTIVE) {
            throw new RuntimeException("From account is not active");
        }

        if (toAccount.getStatus() != Account.AccountStatus.ACTIVE) {
            throw new RuntimeException("To account is not active");
        }

        // Check balance
        if (fromAccount.getAvailableBalance().compareTo(transactionDto.getAmount()) < 0) {
            throw new RuntimeException("Insufficient funds");
        }

        // Check transfer limits
        validateTransferLimits(user.getId(), transactionDto.getAmount());

        // Create transaction
        Transaction transaction = Transaction.builder()
                .transactionId(generateTransactionId())
                .transactionType(transactionDto.getTransactionType())
                .amount(transactionDto.getAmount())
                .description(transactionDto.getDescription())
                .fromAccount(fromAccount)
                .toAccount(toAccount)
                .referenceNumber(transactionDto.getReferenceNumber())
                .status(Transaction.TransactionStatus.PENDING)
                .build();

        // AI Fraud Detection
        BigDecimal fraudScore = fraudDetectionService.analyzeFraudRisk(transaction, user);
        transaction.setFraudScore(fraudScore);
        
        if (fraudDetectionService.shouldFlagTransaction(fraudScore)) {
            transaction.setStatus(Transaction.TransactionStatus.FLAGGED);
            transaction.setAiAnalysis(fraudDetectionService.generateFraudAnalysisReport(transaction, fraudScore));
            log.warn("Transaction flagged for fraud review: {} (score: {})", 
                    transaction.getTransactionId(), fraudScore);
        } else {
            // Process the transaction
            processTransactionExecution(transaction, fromAccount, toAccount);
        }

        Transaction savedTransaction = transactionRepository.save(transaction);
        log.info("Transaction processed: {} with status: {}", 
                savedTransaction.getTransactionId(), savedTransaction.getStatus());
        
        return savedTransaction;
    }

    @Transactional
    public void approveTransaction(Long transactionId) {
        Transaction transaction = transactionRepository.findById(transactionId)
                .orElseThrow(() -> new RuntimeException("Transaction not found"));

        if (transaction.getStatus() != Transaction.TransactionStatus.FLAGGED) {
            throw new RuntimeException("Transaction is not flagged for approval");
        }

        processTransactionExecution(transaction, transaction.getFromAccount(), transaction.getToAccount());
        transactionRepository.save(transaction);
        
        log.info("Flagged transaction approved and processed: {}", transaction.getTransactionId());
    }

    private void processTransactionExecution(Transaction transaction, Account fromAccount, Account toAccount) {
        // Update balances
        BigDecimal newFromBalance = fromAccount.getBalance().subtract(transaction.getAmount());
        BigDecimal newToBalance = toAccount.getBalance().add(transaction.getAmount());

        accountService.updateBalance(fromAccount.getId(), newFromBalance);
        accountService.updateBalance(toAccount.getId(), newToBalance);

        // Update transaction status
        transaction.setStatus(Transaction.TransactionStatus.COMPLETED);
        transaction.setProcessedAt(LocalDateTime.now());
    }

    public Page<Transaction> getTransactionHistory(Account account, Pageable pageable) {
        return transactionRepository.findByFromAccountOrToAccountOrderByCreatedAtDesc(
                account, account, pageable);
    }

    public List<Transaction> getSuspiciousTransactions() {
        return transactionRepository.findSuspiciousTransactions(new BigDecimal("0.8"));
    }

    private void validateTransferLimits(Long userId, BigDecimal amount) {
        // Check daily limit
        LocalDateTime startOfDay = LocalDateTime.now().withHour(0).withMinute(0).withSecond(0);
        BigDecimal dailyTotal = transactionRepository.getTotalTransferAmountByUserSince(userId, startOfDay);
        
        if (dailyTotal != null && dailyTotal.add(amount).compareTo(dailyTransferLimit) > 0) {
            throw new RuntimeException("Daily transfer limit exceeded");
        }

        // Check monthly limit
        LocalDateTime startOfMonth = LocalDateTime.now().withDayOfMonth(1).withHour(0).withMinute(0).withSecond(0);
        BigDecimal monthlyTotal = transactionRepository.getTotalTransferAmountByUserSince(userId, startOfMonth);
        
        if (monthlyTotal != null && monthlyTotal.add(amount).compareTo(monthlyTransferLimit) > 0) {
            throw new RuntimeException("Monthly transfer limit exceeded");
        }
    }

    private String generateTransactionId() {
        return "TXN" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }
}