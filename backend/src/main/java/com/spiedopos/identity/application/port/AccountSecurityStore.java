package com.spiedopos.identity.application.port;

import com.spiedopos.identity.domain.AccountSecurity.*;
import java.util.*;

public interface AccountSecurityStore {
  Optional<Owner> owner(long id);

  Optional<Owner> recoveryOwner(String username, String email);

  boolean takeLimit(String key, int max, int windowSeconds, int cooldownSeconds);

  boolean createCode(Owner expected, Code code);

  boolean changePassword(Owner expected, String hash);

  boolean verifyEmail(long actorId, UUID requestId, String code);

  boolean resetPassword(UUID requestId, String code, String hash);
}
