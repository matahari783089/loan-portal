# 0008 Sign-in with tokens from Keycloak

**Status:** Accepted, 23 Dec 2026. Proposed on 22 Dec 2026 with the LP-4 part 1 spec
([design](../specs/LP-4-roles/design.md), D-1 to D-4), to be accepted once LP-4 task 6 confirmed in the running app
what the Decision relies on. It did ([code.md](../specs/LP-4-roles/code.md), task 6): the app starts and answers
the public estimate while Keycloak is down, and tokens from the host carry the issuer the app inside compose accepts.

## Context

Every endpoint is open today ([architecture.md](../architecture.md), "Security"). LP-4 adds four roles: Lending
officer, Assessor, Manager, and a read-only role for other systems. People will sign in through the Angular front end
(Day 15), and other systems will read through LP-29's export with the read-only role, so the service needs a way for
both people and systems to prove who they are and which roles they hold. Nothing is deployed yet, so this runs
locally, next to loan-portal in `compose.yaml`.

## Options considered

1. **Username and password on every request (HTTP Basic)**, with users and roles in loan-portal's configuration.
   The least to build, but the browser front end would send a password with every request, and every other system
   would need an account in loan-portal. Moving to tokens later would mean a superseding ADR and rework.
2. **Self-issued tokens:** a loan-portal login endpoint checks a password and signs a JWT with its own RSA private
   key; every other endpoint checks the signature with the public key. No extra container, but loan-portal then owns
   passwords, the login page, lockout and key rotation.
3. **Spring Authorization Server** (`spring-security-oauth2-authorization-server`, part of Spring Security, Apache-2.0,
   in the 7.1.2 release that Spring Boot 4.1.2 brings, with `spring-boot-starter-security-oauth2-authorization-server`
   4.1.2; maintained, with 7.2.1 its latest release; checked on 22 Dec 2026 on Maven Central: the 7.1.2 POM's licence
   and source repository, and the artifact's release list): a sign-in server written with Spring, as a second
   application. Standard tokens, but the login page, users and clients are code we write and keep.
4. **Keycloak**, an open-source identity provider, in its own container (Apache-2.0, actively maintained, release
   26.8.4 of 21 Dec 2026, an official image at `quay.io/keycloak/keycloak` with a `start-dev` mode; checked on
   22 Dec 2026 at [github.com/keycloak/keycloak](https://github.com/keycloak/keycloak), its
   [releases](https://github.com/keycloak/keycloak/releases) and [Keycloak on
   Docker](https://www.keycloak.org/getting-started/getting-started-docker)):
   it keeps the users, roles and clients, shows the login page, and issues OpenID Connect tokens. loan-portal is an
   OAuth2 resource server: it only checks each token's signature, issuer, audience and expiry, and reads the roles.

## Decision

Option 4, chosen by the user on 22 Dec 2026. loan-portal checks a bearer token (a JWT signed by Keycloak) on every
request except the public allow list, with Spring Security's OAuth2 resource server. The token must come from the
`loan-portal` realm (`iss`), name `loan-portal` as its audience (`aud`), and be within its validity times. Roles come
from the token's realm roles. Keycloak runs from `compose.yaml` and imports the realm from a file in the repository at
startup; the test users' passwords and the clients' secrets come from environment variables, never from the file.
The signing keys are fetched from Keycloak's key set (`jwk-set-uri`), which Spring Security's documentation says
is not contacted at startup, so loan-portal and its tests can start without Keycloak; this is checked in the
running app before it is relied on (LP-4 task 6).

## Consequences

- loan-portal never sees a password. Login, lockout and password rules are Keycloak's.
- People sign in through the front end; other systems use their own client with a secret (client credentials) and
  get only the read-only role.
- The tests need no Keycloak: Spring Security's test support makes tokens with any roles.
- Swapping Keycloak for a hosted provider changes configuration, not code, as long as it issues OpenID Connect
  tokens with the roles in a claim loan-portal reads.
- One more container to run locally, and one more thing to set up before the app can be called by hand.

## Caveats

- **Development mode only.** The container runs `start-dev`, which Keycloak describes as the mode to "try out
  Keycloak for the first time to get it up and running quickly"; production mode is for "deployments of Keycloak in
  production environments" ([Keycloak, Configuring Keycloak](https://www.keycloak.org/server/configuration)). A real
  deployment needs production mode, TLS and its own database.
- **Realm changes aren't applied to an existing realm.** At startup, if the realm already exists "the import
  operation is skipped" ([Keycloak, Importing and exporting
  realms](https://www.keycloak.org/server/importExport)), so a change to the realm file needs the realm deleted or
  Keycloak's data reset.
- **The issuer must be the same everywhere.** Tokens carry the address they were issued from, and loan-portal checks
  it. Inside compose the app reaches Keycloak by another address than a browser on the host does, so Keycloak's
  hostname is fixed as a full URL (`KC_HOSTNAME`; [Keycloak, Configuring the
  hostname](https://www.keycloak.org/server/hostname)) and loan-portal fetches keys from `jwk-set-uri` while still
  checking `iss`: "We still specify the `issuer-uri` so that Resource Server still validates the `iss` claim"
  ([Spring Security, OAuth 2.0 Resource Server
  JWT](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html)).
- **The docs read were a newer version.** The Spring Security page read on 22 Dec 2026 was for 7.2.1, and this
  project uses 7.1.2. Each setting is tried in the running app before it is relied on (INC-14).
