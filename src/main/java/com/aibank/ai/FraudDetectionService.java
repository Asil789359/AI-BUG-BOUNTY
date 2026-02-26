package com.aibank.ai;

import com.aibank.model.Transaction;
import com.aibank.model.User;
import com.aibank.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.ChatClient;
import org.springframework.ai.chat.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class FraudDetectionService {

    private final ChatClient chatClient;
    private final TransactionRepository transactionRepository;

    @Value("${app.ai.fraud-detection.threshold}")
    private BigDecimal fraudThreshold;

    public BigDecimal analyzeFraudRisk(Transaction transaction, User user) {
        try {
            // Get user's transaction history
            List<Transaction> recentTransactions = transactionRepository
                    .findTransactionsByAccountAndDateRange(
                            transaction.getFromAccount().getId(),
                            LocalDateTime.now().minusDays(30),
                            LocalDateTime.now()
                    );

            // Build context for AI analysis
            String transactionContext = buildTransactionContext(transaction, user, recentTransactions);
            
            // Create AI prompt for fraud detection
            PromptTemplate promptTemplate = new PromptTemplate("""
                Analyze this banking transaction for fraud risk and return a risk score between 0.0 and 1.0.
                
                Transaction Details:
                {transactionContext}
                
                Consider these factors:
                1. Transaction amount vs user's typical spending
                2. Time of transaction
                3. Frequency of similar transactions
                4. Geographic patterns (if available)
                5. Account age and history
                
                Return only a decimal number between 0.0 (no risk) and 1.0 (high risk).
                """);

            Prompt prompt = promptTemplate.create(Map.of("transactionContext", transactionContext));
            ChatResponse response = chatClient.call(prompt);
            
            String scoreText = response.getResult().getOutput().getContent().trim();
            BigDecimal fraudScore = new BigDecimal(scoreText);
            
            log.info("Fraud analysis completed for transaction {}: score = {}", 
                    transaction.getTransactionId(), fraudScore);
            
            return fraudScore;
            
        } catch (Exception e) {
            log.error("Error in fraud detection analysis", e);
            // Return moderate risk score if AI analysis fails
            return new BigDecimal("0.5");
        }
    }

    public String generateFraudAnalysisReport(Transaction transaction, BigDecimal fraudScore) {
        try {
            PromptTemplate promptTemplate = new PromptTemplate("""
                Generate a brief fraud analysis report for this transaction:
                
                Transaction ID: {transactionId}
                Amount: ${amount}
                Type: {transactionType}
                Fraud Score: {fraudScore}
                
                Provide a 2-3 sentence explanation of the risk assessment and any recommended actions.
                """);

            Map<String, Object> variables = Map.of(
                    "transactionId", transaction.getTransactionId(),
                    "amount", transaction.getAmount(),
                    "transactionType", transaction.getTransactionType(),
                    "fraudScore", fraudScore
            );

            Prompt prompt = promptTemplate.create(variables);
            ChatResponse response = chatClient.call(prompt);
            
            return response.getResult().getOutput().getContent();
            
        } catch (Exception e) {
            log.error("Error generating fraud analysis report", e);
            return "Fraud analysis completed with score: " + fraudScore;
        }
    }

    public boolean shouldFlagTransaction(BigDecimal fraudScore) {
        return fraudScore.compareTo(fraudThreshold) > 0;
    }

    private String buildTransactionContext(Transaction transaction, User user, List<Transaction> recentTransactions) {
        StringBuilder context = new StringBuilder();
        
        context.append("User: ").append(user.getUsername()).append("\n");
        context.append("Account Age: ").append(user.getCreatedAt()).append("\n");
        context.append("Current Transaction Amount: $").append(transaction.getAmount()).append("\n");
        context.append("Transaction Type: ").append(transaction.getTransactionType()).append("\n");
        context.append("Transaction Time: ").append(transaction.getCreatedAt()).append("\n");
        
        if (!recentTransactions.isEmpty()) {
            context.append("Recent Transaction History (last 30 days):\n");
            BigDecimal totalAmount = BigDecimal.ZERO;
            int count = 0;
            
            for (Transaction t : recentTransactions) {
                if (count < 10) { // Limit to last 10 transactions
                    context.append("- $").append(t.getAmount())
                           .append(" (").append(t.getTransactionType()).append(") ")
                           .append(t.getCreatedAt()).append("\n");
                }
                totalAmount = totalAmount.add(t.getAmount());
                count++;
            }
            
            BigDecimal avgAmount = totalAmount.divide(new BigDecimal(count), 2, BigDecimal.ROUND_HALF_UP);
            context.append("Average transaction amount: $").append(avgAmount).append("\n");
            context.append("Total transactions in period: ").append(count).append("\n");
        }
        
        return context.toString();
    }
}