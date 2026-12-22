package dev.agentgw;

public class NotFoundException extends RuntimeException {
    public NotFoundException(String message) {
        super(message);
    }
}