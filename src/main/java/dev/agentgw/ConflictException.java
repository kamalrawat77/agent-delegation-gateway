package dev.agentgw;

public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}