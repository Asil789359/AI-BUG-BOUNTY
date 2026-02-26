package com.aibank.repository;

import com.aibank.model.Account;
import com.aibank.model.Transaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    Optional<Transaction> findByTransactionId(String transactionId);
    
    Page<Transaction> findByFromAccountOrToAccountOrderByCreatedAtDesc(
            Account fromAccount, Account toAccount, Pageable pageable);

    @Query("SELECT t FROM Transaction t WHERE (t.fromAccount.id = :accountId OR t.toAccount.id = :accountId) " +
           "AND t.createdAt BETWEEN :startDate AND :endDate ORDER BY t.createdAt DESC")
    List<Transaction> findTransactionsByAccountAndDateRange(
            @Param("accountId") Long accountId,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate);

    @Query("SELECT SUM(t.amount) FROM Transaction t WHERE t.fromAccount.user.id = :userId " +
           "AND t.transactionType = 'TRANSFER' AND t.status = 'COMPLETED' " +
           "AND t.createdAt >= :startDate")
    BigDecimal getTotalTransferAmountByUserSince(@Param("userId") Long userId, @Param("startDate") LocalDateTime startDate);

    @Query("SELECT t FROM Transaction t WHERE t.fraudScore > :threshold AND t.status = 'FLAGGED'")
    List<Transaction> findSuspiciousTransactions(@Param("threshold") BigDecimal threshold);

    @Query("SELECT COUNT(t) FROM Transaction t WHERE t.fromAccount.user.id = :userId " +
           "AND t.createdAt >= :startDate AND t.status = 'FAILED'")
    Long countFailedTransactionsByUserSince(@Param("userId") Long userId, @Param("startDate") LocalDateTime startDate);
}