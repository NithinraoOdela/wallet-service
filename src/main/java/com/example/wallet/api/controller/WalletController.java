package com.example.wallet.api.controller;

import com.example.wallet.api.dto.WalletBalanceResponse;
import com.example.wallet.api.dto.WalletOperationRequest;
import com.example.wallet.domain.entity.Wallet;
import com.example.wallet.domain.service.WalletService;
import com.example.wallet.domain.repository.WalletRepository;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class WalletController {

	private static final Logger log = LoggerFactory.getLogger(WalletController.class);

	private final WalletService walletService;
	private final WalletRepository walletRepository;

	public WalletController(WalletService walletService, WalletRepository walletRepository) {
		this.walletService = walletService;
		this.walletRepository = walletRepository;
	}

	@PostMapping("/wallet")
	@ResponseStatus(HttpStatus.OK)
	public void processWalletOperation(@RequestBody @Valid WalletOperationRequest request,
			@RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
		log.info("Received wallet operation request: walletId={}, operationType={}, amount={}, idempotencyKey={}",
				request.getWalletId(), request.getOperationType(), request.getAmount(), idempotencyKey);
		try {
			walletService.processOperation(request.getWalletId(), request.getOperationType(), request.getAmount(),
					idempotencyKey);
			log.info("Successfully processed wallet operation: walletId={}, operationType={}", request.getWalletId(),
					request.getOperationType());
		} catch (Exception e) {
			log.error("Failed to process wallet operation: walletId={}, operationType={}, error={}",
					request.getWalletId(), request.getOperationType(), e.getMessage(), e);
			throw e;
		}
	}

	@GetMapping("/wallets/{walletId}")
	public WalletBalanceResponse getBalance(@PathVariable UUID walletId) {
		log.info("Fetching wallet balance for walletId={}", walletId);
		Wallet wallet = walletRepository.findById(walletId).orElseThrow(() -> {
			log.warn("Wallet not found: walletId={}", walletId);
			return new RuntimeException("Wallet not found");
		});

		WalletBalanceResponse response = new WalletBalanceResponse(wallet.getId(), wallet.getBalance());
		log.info("Returning wallet balance: walletId={}, balance={}", walletId, wallet.getBalance());
		return response;
	}
}
