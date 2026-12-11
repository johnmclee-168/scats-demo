// Guard for the cloud suite: it only runs with E2E_CLOUD=1, against an approved AWS environment.
export const cloudEnabled = process.env.E2E_CLOUD === '1';
export const todayUtc = () => new Date().toISOString().slice(0, 10);
