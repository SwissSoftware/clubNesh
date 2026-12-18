/** Shapes of `AuthController` / `TokenController` in the backend (`ch.clubnesh.auth`). */
export type Role = 'ADMIN' | 'TREASURER' | 'TRAINER';

export type ClubAccess = { id: string; code: string; name: string; roles: Role[] };

export type Me = {
  id: string;
  email: string;
  displayName: string | null;
  platformOperator: boolean;
  clubs: ClubAccess[];
  activeClubId: string | null;
  roles: Role[];
};

export type LoginResponse = { token: string; user: Me };

export type TokenInfo = { purpose: 'INVITATION' | 'PASSWORD_RESET'; email: string };
