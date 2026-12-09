package com.spiedopos.identity.api;

/** Identidad técnica explícita. No autentica a una persona ni permite administrar cuentas. */
public interface CounterIdentity {
  long actorForBranch(long branchId);
}
