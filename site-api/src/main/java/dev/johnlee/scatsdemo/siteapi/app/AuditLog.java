package dev.johnlee.scatsdemo.siteapi.app;

import java.util.Map;

/** Port for the audit trail of user writes (who did what to which resource). */
public interface AuditLog {

  void record(String actorSub, String action, String target, Map<String, Object> detail);
}
