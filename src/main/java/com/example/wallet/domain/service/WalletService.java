package com.example.wallet.domain.service;

import com.example.wallet.domain.entity.OperationType;
import com.example.wallet.domain.entity.WalletTransaction;
import com.example.wallet.domain.exception.DuplicateOperationException;
import com.example.wallet.domain.exception.InsufficientFundsException;
import com.example.wallet.domain.exception.WalletNotFoundException;
import com.example.wallet.domain.repository.WalletRepository;
import com.example.wallet.domain.repository.WalletTransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class WalletService {

	private static final Logger log = LoggerFactory.getLogger(WalletService.class);

	private final WalletRepository walletRepository;
	private final WalletTransactionRepository transactionRepository;

	public WalletService(WalletRepository walletRepository, WalletTransactionRepository transactionRepository) {
		this.walletRepository = walletRepository;
		this.transactionRepository = transactionRepository;
	}

	@Transactional
	public void processOperation(UUID walletId, OperationType operationType, long amount, String idempotencyKey) {
		log.debug("Processing wallet operation: walletId={}, operationType={}, amount={}, idempotencyKey={}", walletId,
				operationType, amount, idempotencyKey);

		// 1️⃣ Idempotency check
		if (idempotencyKey != null) {
			transactionRepository.findByWalletIdAndIdempotencyKey(walletId, idempotencyKey).ifPresent(tx -> {
				log.warn("Duplicate operation detected: walletId={}, idempotencyKey={}", walletId, idempotencyKey);
				throw new DuplicateOperationException();
			});
		}

		Instant now = Instant.now();

		int rowsAffected;

		if (operationType == OperationType.DEPOSIT) {
			log.debug("Attempting deposit: walletId={}, amount={}", walletId, amount);
			rowsAffected = walletRepository.deposit(walletId, amount, now);

			if (rowsAffected == 0) {
				log.info("Wallet not found, creating new wallet: walletId={}, initialAmount={}", walletId, amount);
				walletRepository.createWallet(walletId, amount, now, now);
			}

		} else { // WITHDRAW
			log.debug("Attempting withdrawal: walletId={}, amount={}", walletId, amount);
			rowsAffected = walletRepository.withdraw(walletId, amount, now);

			if (rowsAffected == 0) {
				if (walletRepository.existsById(walletId)) {
					log.warn("Insufficient funds for withdrawal: walletId={}, amount={}", walletId, amount);
					throw new InsufficientFundsException();
				} else {
					log.warn("Wallet not found for withdrawal: walletId={}", walletId);
					throw new WalletNotFoundException();
				}
			}
		}

		// 3️⃣ Record transaction
		WalletTransaction tx = new WalletTransaction(UUID.randomUUID(), walletId, operationType, amount, idempotencyKey,
				now);
		transactionRepository.save(tx);
		log.info("Transaction recorded: txId={}, walletId={}, operationType={}, amount={}", tx.getId(), walletId,
				operationType, amount);
	}
}
