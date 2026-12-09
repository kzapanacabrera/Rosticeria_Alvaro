package com.spiedopos.identity.application.port;

import com.spiedopos.identity.domain.Account;
import com.spiedopos.identity.domain.BranchAccess;
import java.util.List;
import java.util.Optional;

public interface IdentityStore {
  Optional<Account> findByUsername(String username);

  Optional<Account> findById(long id);

  List<BranchAccess> branches(long userId);

  void recordLogin(long userId);
}
