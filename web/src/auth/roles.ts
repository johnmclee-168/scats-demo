/*
 * Roles of the signed-in user, read from the access token (Keycloak realm_access.roles or Cognito
 * cognito:groups) and expanded by the same hierarchy as the APIs: admin > operator > viewer. Only
 * used to show or hide controls; the APIs enforce every rule themselves.
 */
export type Role = 'viewer' | 'operator' | 'admin';

const IMPLIES: Record<Role, Role[]> = { admin: ['admin', 'operator', 'viewer'], operator: ['operator', 'viewer'], viewer: ['viewer'] };

function payload(token: string | undefined): Record<string, unknown> {
  const part = token?.split('.')[1];
  if (!part) return {};
  try {
    const b64 = part.replace(/-/g, '+').replace(/_/g, '/').padEnd(Math.ceil(part.length / 4) * 4, '=');
    return JSON.parse(atob(b64)) as Record<string, unknown>;
  } catch {
    return {};
  }
}

export function rolesFromToken(token: string | undefined): Set<Role> {
  const claims = payload(token);
  const raw = [
    ...(((claims.realm_access as { roles?: unknown } | undefined)?.roles as unknown[] | undefined) ?? []),
    ...((claims['cognito:groups'] as unknown[] | undefined) ?? []),
  ];
  const roles = new Set<Role>();
  for (const r of raw) if (typeof r === 'string' && r in IMPLIES) IMPLIES[r as Role].forEach((x) => roles.add(x));
  return roles;
}

/** Operators (and admins) may add notes and acknowledge alerts. */
export function canOperate(token: string | undefined): boolean {
  return rolesFromToken(token).has('operator');
}
