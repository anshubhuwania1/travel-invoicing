package com.navan.travel.exception;

/** The resource the client asked to create is already stored; carries its id so the client can use it. */
public class AlreadyExistsException extends ConflictException {

    private final String existingId;

    public AlreadyExistsException(String message, String existingId) {
        super(message);
        this.existingId = existingId;
    }

    public String getExistingId() {
        return existingId;
    }
}
