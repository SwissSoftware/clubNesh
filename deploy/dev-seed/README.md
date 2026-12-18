# Testdaten für die lokale Entwicklung

Synthetische Vereine und Konten (keine echten Personen), z. B. für die Prüfung im Browser. Nur für die lokale
Entwicklungsdatenbank aus `deploy/docker-compose.dev.yml`.

| Konto | Testverein Alpha (`test-alpha`) | Testverein Beta (`test-beta`, ohne Logo) |
| --- | --- | --- |
| `admin@example.ch` | Admin | Trainer |
| `trainer@example.ch` | Trainer | – |

Passwort aller Testkonten: `dev-5f0f204e11f9`

Einspielen (wiederholbar, ändert bestehende Daten nicht):

```sh
docker exec -i clubnesh-dev-postgres-1 psql -U postgres -d clubnesh < deploy/dev-seed/test-clubs.sql
```
