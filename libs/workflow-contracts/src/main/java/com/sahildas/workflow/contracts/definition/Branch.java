package com.sahildas.workflow.contracts.definition;

/**
 * One branch of a CONDITION step: if {@code when} evaluates to true, the run continues at {@code next}.
 */
public record Branch(String when, String next) {
}
