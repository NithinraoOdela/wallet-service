package com.example.wallet.domain.exception;

public class DuplicateOperationException extends RuntimeException {
	public DuplicateOperationException() {
		super("Duplicate operation");
	}
}
