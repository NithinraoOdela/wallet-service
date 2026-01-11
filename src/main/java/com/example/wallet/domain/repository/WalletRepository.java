package com.example.wallet.domain.repository;

import com.example.wallet.domain.entity.Wallet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface WalletRepository extends JpaRepository<Wallet, UUID> {

	/**
	 * Atomic deposit. Returns number of rows affected (0 or 1).
	 */
	@Modifying
	@Query(value = """
			UPDATE wallets
			SET balance = balance + :amount,
			    updated_at = :updatedAt
			WHERE id = :walletId
			""", nativeQuery = true)
	int deposit(@Param("walletId") UUID walletId, @Param("amount") long amount, @Param("updatedAt") Instant updatedAt);

	/**
	 * Atomic withdraw with balance check. Prevents negative balance at DB level.
	 */
	@Modifying
	@Query(value = """
			UPDATE wallets
			SET balance = balance - :amount,
			    updated_at = :updatedAt
			WHERE id = :walletId
			  AND balance >= :amount
			""", nativeQuery = true)
	int withdraw(@Param("walletId") UUID walletId, @Param("amount") long amount, @Param("updatedAt") Instant updatedAt);

	/**
	 * Create wallet (used for lazy creation on first deposit).
	 */
	@Modifying
	@Query(value = """
			INSERT INTO wallets (id, balance, created_at, updated_at)
			VALUES (:walletId, :balance, :createdAt, :updatedAt)
			""", nativeQuery = true)
	void createWallet(@Param("walletId") UUID walletId, @Param("balance") long balance,
			@Param("createdAt") Instant createdAt, @Param("updatedAt") Instant updatedAt);
}
