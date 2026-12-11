// Roles from the access token (Keycloak or Cognito), expanded admin > operator > viewer.
import { describe, expect, it } from 'vitest';
import { canOperate, rolesFromToken } from './roles';
import { fakeToken } from '../test-utils';

describe('roles', () => {
  it('reads Keycloak realm roles and expands the hierarchy', () => {
    expect([...rolesFromToken(fakeToken(['admin']))].sort()).toEqual(['admin', 'operator', 'viewer']);
    expect([...rolesFromToken(fakeToken(['viewer', 'offline_access']))]).toEqual(['viewer']);
  });

  it('reads Cognito groups', () => {
    const b64 = (o: unknown) => btoa(JSON.stringify(o)).replace(/=+$/, '');
    expect(canOperate(`${b64({})}.${b64({ 'cognito:groups': ['operator'] })}.x`)).toBe(true);
  });

  it('lets operators and admins operate, not viewers or bad tokens', () => {
    expect(canOperate(fakeToken(['operator']))).toBe(true);
    expect(canOperate(fakeToken(['admin']))).toBe(true);
    expect(canOperate(fakeToken(['viewer']))).toBe(false);
    expect(canOperate(undefined)).toBe(false);
    expect(canOperate('not-a-jwt')).toBe(false);
    expect(canOperate('a.%%%.c')).toBe(false);
  });
});
