package com.spiedopos.printing.domain.exception;

import com.spiedopos.shared.infrastructure.exception.DomainException;

public class PrinterCommunicationException extends DomainException {
    public PrinterCommunicationException(String message) {
        super(message);
    }

    public PrinterCommunicationException(String message, Throwable cause) {
        super(message, cause);
    }
}
