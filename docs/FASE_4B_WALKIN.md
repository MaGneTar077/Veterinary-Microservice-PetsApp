# Fase 4B — Walk-in: pacientes sin app

Implementación del contrato `docs/integracion/WALKIN_CONTRATO.md` (secciones 2, 3, 6, 7, 8, 9, 10)
del lado de Veterinary. Pets no está desplegado todavía — todo lo que depende de él (`PetsServicePort`)
se probó con mocks; los endpoints públicos de este documento ya están implementados y probados del
lado de Veterinary.

## Qué resuelve

Una clínica atiende a una persona que no tiene la app. La recepción registra la mascota y el
contacto del dueño; la clínica ya puede atenderla (`access`/`shared` dan acceso). Después le entrega
al dueño un enlace de reclamo. Cuando el dueño crea su cuenta y lo acepta (del lado de Pets), la
mascota pasa a ser suya y la clínica la sigue viendo como paciente — sin que el dueño pierda la
relación con la clínica.

## Diferencia frente al contrato original

El contrato (`WALKIN_CONTRATO.md` §6.3/§8) proponía una columna/valores nuevos
(`origin VARCHAR(12)`, `APP_SHARED`/`WALK_IN`). Veterinary **ya tenía** esa columna desde la Fase 4A
(`veterinary_patients.origin VARCHAR(20)`, default `SHARED_BY_OWNER`, CHECK
`SHARED_BY_OWNER`/`REGISTERED_BY_CLINIC`). Se decidió **no renombrar nada existente**: todo lo de
abajo usa `SHARED_BY_OWNER`/`REGISTERED_BY_CLINIC`, no `APP_SHARED`/`WALK_IN`. No hubo script SQL
nuevo para esta fase.

## Rutas nuevas (token de clínica, por el gateway)

| Método | Ruta | Permiso |
|---|---|---|
| `POST` | `/api/veterinary/{veterinaryId}/patients/walk-in` | `PATIENT_REGISTER` |
| `POST` | `/api/veterinary/{veterinaryId}/patients/{petId}/claim-invitation` | `PATIENT_REGISTER` |

`PATIENT_REGISTER` ya lo tienen los 5 roles de clínica (`OWNER`, `ADMIN`, `VETERINARIAN`,
`ASSISTANT`, `RECEPTIONIST`) — no se agregó ningún permiso nuevo.

### `POST /api/veterinary/{veterinaryId}/patients/walk-in`

Registra la mascota de un dueño sin app. La clínica debe estar `ACTIVE`.

```json
// Request
{
  "pet": { "name": "Luna", "species": "DOG", "breed": "Criollo", "sex": "FEMALE", "birthDate": "2022-03-10" },
  "owner": { "fullName": "Laura Pérez", "phone": "+573001234567" }
}
```

`owner.fullName` obligatorio; al menos uno entre `phone` y `email`.

```json
// 201
{
  "petId": "bb22cc33-dd44-4ee5-8ff6-778899001122",
  "claimStatus": "UNCLAIMED",
  "claimInvitationExpiresAt": null,
  "ownerContact": { "fullName": "Laura Pérez", "phone": "+573001234567", "email": null }
}
```

Errores: `400 OWNER_CONTACT_REQUIRED` (contacto incompleto), `400 INVALID_PHONE`/`400 VALIDATION_ERROR`
(Pets rechazó los datos), `409 CLINIC_NOT_ACTIVE`, `503 EXTERNAL_SERVICE_UNAVAILABLE` (Pets caído),
más los de multi-tenant (`403 TENANT_MISMATCH` con token de otra clínica).

### `POST /api/veterinary/{veterinaryId}/patients/{petId}/claim-invitation`

Sin cuerpo. Solo funciona sobre un paciente que esta misma clínica registró como walk-in.

```json
// 200
{
  "inviteLink": "https://myanimalog.invalid/claim/8fQ3z...",
  "expiresAt": "2026-12-04T15:00:00Z",
  "claimStatus": "INVITED"
}
```

`inviteLink` se arma con `{CLAIM_BASE_URL}/{token}` — ver variables de entorno abajo.

Errores: `404 PATIENT_NOT_FOUND` (no es un paciente walk-in de esta clínica — mismo error que un
paciente de otra clínica), `409 ALREADY_CLAIMED`, `409 CLINIC_NOT_ACTIVE`.

## Cambios en endpoints existentes

- `GET /api/veterinary/{veterinaryId}/patients` y `GET .../patients/{petId}`: cada paciente agrega
  `origin` (`SHARED_BY_OWNER` | `REGISTERED_BY_CLINIC`), `claimStatus`, `claimInvitationExpiresAt` y
  `ownerContact` (solo si `claimStatus != CLAIMED`; `null` en el resto de los casos). `ownerContact`
  nunca sale de otra clínica distinta de la que registró la mascota — la consulta ya está escopada
  por `veterinaryId`.
- `GET /internal/veterinaries/{id}/patients/{petId}/access` (Medical): sin cambios de código — ya
  daba `hasAccess` para un paciente `GRANTED` sin importar si tiene dueño, confirmado con un test
  nuevo.
- `GET /internal/veterinaries/{id}/patients/{petId}/shared` (Calendar): ahora da `true` también para
  un paciente `REGISTERED_BY_CLINIC` con consentimiento activo, aunque no tenga dueño vinculado
  todavía (antes exigía siempre un dueño `LINKED`).
- Revocar (el dueño, después de reclamar) sigue siendo la misma operación de la 4A
  (`DELETE /api/veterinary/me/linked-veterinaries/{veterinaryId}/pets/{petId}`): `access`/`shared`
  pasan a `false` igual que con cualquier otro paciente.

## Endpoint interno nuevo (lo llama Pets)

`POST /internal/veterinaries/{veterinaryId}/patients/{petId}/claimed` — `X-Internal-Api-Key`.

```json
{
  "userId": "aa11bb22-cc33-4dd4-8ee5-ff6677889900",
  "ownerContact": { "fullName": "Laura Pérez", "phone": "+573001234567", "email": "laura@correo.com" }
}
```

Responde `204`, idempotente. Crea o reactiva el vínculo `LINKED` del dueño con la clínica (mismo
camino que `LinkToVeterinary` de la 4A) y le asigna `grantedBy` al paciente walk-in. No es un
requisito para que el reclamo "valga" del lado de Pets — si esta llamada falla, el dueño sigue viendo
la mascota como suya en Pets; Veterinary lo repara al listar pacientes (siguiente sección).

## Reconciliación (bloque g, implementado)

`GET /api/veterinary/{veterinaryId}/patients` repara, de forma best-effort, el caso en que la llamada
`claimed` de arriba falló: si un paciente `REGISTERED_BY_CLINIC` resulta `claimStatus=CLAIMED` (según
Pets) con un dueño conocido y todavía no hay vínculo `LINKED`, Veterinary lo crea en el momento del
listado. Nunca rompe el listado si falla (se loguea y se ignora). No se aplica al detalle de un solo
paciente (`GET .../patients/{petId}`), solo al listado paginado.

## Variables de entorno

| Variable | Requerida | Default | Uso |
|---|---|---|---|
| `CLAIM_BASE_URL` | No | `` (vacío) | Ruta del frontend del dueño que recibe el token de reclamo. El enlace se arma como `{CLAIM_BASE_URL}/<token>`. Vacía = el enlace sale sin dominio (`/<token>`, inservible desde un link pero el token sigue funcionando si se pega a mano) — mismo patrón que `LINK_BASE_URL`/`INVITATION_BASE_URL`: la app arranca igual si falta. |

## Pendiente / fuera de alcance de esta entrega

Todo lo del lado de **Pets** (crear la mascota, generar/reenviar el token, el job de limpieza de
contactos, la vista previa y el `accept` público) y el aviso de datos personales del frontend — ver
`WALKIN_CONTRATO.md` §4, §5 y §12. Veterinary ya está listo para integrarse en cuanto Pets despliegue
su parte.
