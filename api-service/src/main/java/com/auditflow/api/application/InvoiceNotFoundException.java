package com.auditflow.api.application;

/** No invoice with that id or number for the tenant. */
public class InvoiceNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public InvoiceNotFoundException(String idOrNumber) {
        super("Invoice " + idOrNumber + " not found");
    }
}
