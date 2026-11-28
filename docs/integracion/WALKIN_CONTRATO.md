# Walk-in: registrar pacientes sin app y reclamo por el dueño

> Contrato compartido entre **Pets**, **Veterinary** y los frontends (panel y app). Copiar a `docs/integracion/WALKIN_CONTRATO.md` en cada repo.
> Es una **propuesta**. Cada servicio debe compararla con lo que ya existe (PETS-03, 05 y 06, y el código del panel y de la app), reportar las diferencias y **no cambiar un contrato existente sin avisar**. Si algo ya está definido de otra forma en Pets, gana lo de Pets y se ajusta este documento.

---

## 1. Qué resuelve

Una clínica atiende a una persona que **no tiene la app**. La recepcionista registra a la mascota y los datos de contacto del dueño. La mascota queda en Pets **sin dueño real** y la clínica ya puede atenderla. Después la clínica le entrega al dueño un **enlace o QR**. Cuando el dueño crea su cuenta y lo acepta, la mascota pasa a ser suya y la clínica sigue viéndola como paciente.

## 2. Decisiones tomadas

1. **La clínica conserva el acceso después del reclamo.** El dueño puede revocarlo desde "Clínicas de la mascota" (revocar sigue siendo la operación de la 4A).
2. **Contacto temporal:** se borra al reclamar y a los **90 días** si nadie reclama (configurable).
3. **Invitación:** en la primera versión es un enlace/QR que la clínica entrega. **No hay correo.**
4. **No se recolecta ni se guarda número de documento del dueño.** Datos mínimos: nombre y un medio de contacto (teléfono o correo, al menos uno).
5. **Token de reclamo:** 32 bytes aleatorios (SecureRandom, base64url), guardado **solo como hash SHA-256**, de un solo uso, vence a los **14 días** (configurable) y reenviar la invitación invalida el anterior.
6. **Nunca se vincula por coincidencia de correo, teléfono o documento.** Solo el token entrega la mascota.
7. **Un solo error para token inexistente, vencido o usado** (`CLAIM_TOKEN_INVALID`), para que nadie pueda sondear tokens.
8. **Reglas de contacto = reglas de User:** `fullName` con letras Unicode, espacios, guion y apóstrofe (2 a 100, trim, sin `< >` ni caracteres de control); teléfono normalizado a **E.164** con libphonenumber (región por defecto CO), error `INVALID_PHONE`.

## 3. Estados de reclamo (`claim_status`)

`UNCLAIMED` (registrada, sin invitación) → `INVITED` (hay un token vigente) → `CLAIMED` (ya tiene dueño). Las mascotas normales de la app (con dueño desde el inicio) tienen `NONE`, valor que Pets ya expone hacia Medical y Veterinary; `NONE` no participa del flujo de reclamo.
Si el token vence, el estado sigue en `INVITED` y la interfaz lo muestra como vencido comparando `claimInvitationExpiresAt` con la fecha actual. Si PETS-03 ya definió otros valores, se usan esos.

## 4. Pets: API interna (X-Internal-Api-Key, fuera del gateway)

**4.1 Crear la mascota en nombre de una clínica**
`POST /internal/pets/walk-in`
```json
{
  "veterinaryId": "uuid",
  "pet": { "name": "Luna", "species": "...", "breed": "...", "sex": "...", "birthDate": "2022-03-10" },
  "owner": { "fullName": "Laura Pérez", "phone": "3001234567", "email": "laura@correo.com" }
}
```
- `pet`: los campos que Pets **ya exige** para crear una mascota. No inventar campos ni valores.
- `owner.fullName` obligatorio; al menos uno entre `phone` y `email`.
- Respuesta 201: `{ "petId": "uuid", "claimStatus": "UNCLAIMED", "ownerContact": { "fullName": "...", "phone": "+573001234567", "email": "..." } }`
- Se guarda con `created_by_veterinary_id`, sin dueño (`owner` nulo) y con el contacto temporal.
- Errores: 400 `VALIDATION_ERROR`, 400 `INVALID_PHONE`, 400 `OWNER_CONTACT_REQUIRED`.

**4.2 Generar o reenviar la invitación**
`POST /internal/pets/{petId}/claim-invitation`
```json
{ "veterinaryId": "uuid" }
```
- Solo si la mascota fue creada por esa clínica y no está `CLAIMED`.
- Genera un token nuevo, guarda solo su hash y la fecha de vencimiento, e invalida el anterior.
- Respuesta 200: `{ "token": "...", "expiresAt": "2026-12-12T15:00:00Z", "claimStatus": "INVITED" }`. El token **solo se devuelve aquí, una vez**.
- Errores: 404 `PET_NOT_FOUND` (también si es de otra clínica, para no revelarlo), 409 `ALREADY_CLAIMED`.

**4.3 Lectura en lote (ya existe: `POST /internal/pets/batch`)**
Se **agregan** campos, sin cambiar los actuales: `claimStatus`, `claimInvitationExpiresAt`, `createdByVeterinaryId` y `ownerContact` (solo si no está `CLAIMED`).

**4.4 Limpieza de contactos vencidos**
`POST /internal/jobs/pets/purge-unclaimed-contacts` (lo llama Cloud Scheduler). Borra `owner_contact_*` de mascotas no reclamadas con más de `CLAIM_CONTACT_RETENTION_DAYS` días. Respuesta: `{ "purged": 3 }`.

## 5. Pets: API pública (token de usuario, por el gateway)

Dentro de Pets las rutas son `/pets/claims/...` (el gateway quita el prefijo `/api`); el frontend las llama como `/api/pets/claims/...`. El token va en el **cuerpo**, nunca en la URL, para que no quede en logs.

**5.1 Vista previa** `POST /api/pets/claims/preview`  `{ "token": "..." }`
→ 200 `{ "petName": "Luna", "species": "...", "veterinaryName": "Patitas" }` (`veterinaryName` sale de `GET /internal/veterinaries/{id}/summary`; si falla, `null`). Datos mínimos y nada del contacto.

**5.2 Aceptar** `POST /api/pets/claims/accept`  `{ "token": "..." }`
→ 200 `{ "petId": "uuid", "petName": "Luna", "claimStatus": "CLAIMED" }`
Efectos, en una transacción: el dueño es el usuario del token (**nunca** un dato del cliente), `claim_status = CLAIMED`, `claimed_at`, se invalida el token y se **borra el contacto temporal**. Después de confirmar la transacción, Pets llama a Veterinary (sección 7). Esa llamada es best-effort: si falla, el reclamo **no** se revierte.

Errores: 404 `CLAIM_TOKEN_INVALID` (único para inexistente, vencido o usado); 401 sin token de usuario.

## 6. Veterinary: API pública (token de clínica, por el gateway)

**6.1 Registrar paciente sin app** `POST /api/veterinary/{veterinaryId}/patients/walk-in`
- Permiso: el mínimo existente que tengan recepción y personal clínico; si no existe, proponer uno nuevo y avisar.
- La clínica debe estar `ACTIVE` (409 `CLINIC_NOT_ACTIVE`).
- Request: igual al de 4.1, sin `veterinaryId` (sale del token y la ruta).
- Qué hace: llama a Pets (4.1) y crea una fila en `veterinary_patients` con `origin = 'REGISTERED_BY_CLINIC'` y consentimiento activo.
- Respuesta 201: `{ "petId": "uuid", "claimStatus": "UNCLAIMED", "claimInvitationExpiresAt": null, "ownerContact": { ... } }`
- Errores: los de 4.1, 503 `EXTERNAL_SERVICE_UNAVAILABLE` si Pets no responde, y los de multi-tenant ya existentes.

**6.2 Invitación** `POST /api/veterinary/{veterinaryId}/patients/{petId}/claim-invitation`
- Sin cuerpo. Llama a 4.2 y arma el enlace con `CLAIM_BASE_URL`.
- Respuesta 200: `{ "inviteLink": "{CLAIM_BASE_URL}/{token}", "expiresAt": "...", "claimStatus": "INVITED" }`
- `CLAIM_BASE_URL` es la ruta del frontend de la app del dueño (`https://<front>/claim`). Variable nueva, sin espacios.
- Errores: 404 `PATIENT_NOT_FOUND` (no es un paciente walk-in de esa clínica), 409 `ALREADY_CLAIMED`, 409 `CLINIC_NOT_ACTIVE`.

**6.3 Lista y detalle de pacientes** (`GET .../patients` y `.../patients/{petId}`)
Cada paciente agrega: `origin` (`SHARED_BY_OWNER` | `REGISTERED_BY_CLINIC`; la columna ya existe desde 008), `claimStatus`, `claimInvitationExpiresAt` y `ownerContact` (solo si no está `CLAIMED`).

## 7. Veterinary: API interna nueva (la llama Pets)

`POST /internal/veterinaries/{veterinaryId}/patients/{petId}/claimed`
```json
{ "userId": "uuid", "ownerContact": { "fullName": "Laura Pérez", "phone": "+573001234567", "email": "laura@correo.com" } }
```
- Responde 204 y es **idempotente**.
- Crea o reactiva el vínculo del dueño con la clínica (`user_veterinary_link` en `LINKED`) con el snapshot de `ownerContact`, **reutilizando el caso de uso de vinculación de la 4A**, sin duplicar lógica.
- La fila de `veterinary_patients` se mantiene activa.
- Si esta llamada falla, queda el límite conocido: el dueño reclama pero no aparece aún en la lista de clientes. Posible reconciliación: al listar pacientes, si Pets reporta `CLAIMED` y no hay vínculo `LINKED`, crearlo. Es opcional y la decide el paso 1 de Veterinary.

## 8. Cambios a lo ya existente en Veterinary

- **Script:** ninguno para `origin`: la columna ya existe (VARCHAR(20), default `SHARED_BY_OWNER`, CHECK `SHARED_BY_OWNER`/`REGISTERED_BY_CLINIC`). Se usa `REGISTERED_BY_CLINIC` para el walk-in.
- **`access`** (Medical): una fila `REGISTERED_BY_CLINIC` con consentimiento activo da `hasAccess` sin exigir un dueño vinculado.
- **`shared`** (Calendar): consentimiento activo **y** (`origin = 'REGISTERED_BY_CLINIC'` **o** dueño vinculado).
- **Revocar:** si el dueño ya reclamó y revoca, el consentimiento queda revocado y `access` y `shared` pasan a `false`, igual que en la 4A.
- `GET .../clients` sigue listando solo a los dueños vinculados. Un dueño sin reclamar aparece solo como `ownerContact` de su mascota.

## 9. Seguridad y privacidad (obligatorio)

1. Una mascota **sin dueño** no aparece en ninguna lista de ningún usuario y no es accesible por ID para nadie, salvo las llamadas internas. Revisar `PetAccessPolicy` y toda consulta que asuma dueño no nulo (riesgo de `NullPointerException` y de BOLA/IDOR).
2. El token solo se guarda como hash. Comparación en tiempo constante. Nunca en logs ni en URLs.
3. Solo la clínica que creó la mascota puede generar su invitación.
4. El dueño del reclamo sale del JWT, nunca de datos enviados por el cliente.
5. El contacto temporal solo viaja por endpoints internos y solo lo ve la clínica creadora. No se devuelve en respuestas públicas ni se escribe en logs.
6. Después del reclamo, el contacto temporal se borra en Pets.
7. Límite razonable de registros por clínica (propuesta: 60 por hora, configurable) y de intentos de token por usuario.
8. Todo error con el formato del equipo `{timestamp, status, error, message, code}`.

## 10. Variables de entorno

| Servicio | Variable | Valor |
|---|---|---|
| Pets | `CLAIM_TOKEN_TTL_DAYS` | `14` |
| Pets | `CLAIM_CONTACT_RETENTION_DAYS` | `90` |
| Pets | `VETERINARY_SERVICE_URL` | URL de Cloud Run de Veterinary (si no existe ya) |
| Veterinary | `CLAIM_BASE_URL` | `https://<frontend-del-dueño>/claim` (provisional: `https://myanimalog.invalid/claim`) |

Todas sin espacios al inicio ni al final. `INTERNAL_API_KEY` es la misma en todos los servicios.

## 11. Códigos de error nuevos

`INVALID_PHONE`, `OWNER_CONTACT_REQUIRED`, `CLAIM_TOKEN_INVALID`, `ALREADY_CLAIMED`. Se reutilizan: `VALIDATION_ERROR`, `PET_NOT_FOUND`, `PATIENT_NOT_FOUND`, `CLINIC_NOT_ACTIVE`, `EXTERNAL_SERVICE_UNAVAILABLE`, `TENANT_MISMATCH`.

## 12. Orden de entrega y despliegue

1. **Pets:** script, API interna, API pública y job. Merge y despliegue **primero**. Después, las variables de la sección 10.
2. **Veterinary:** script, endpoints, `access`/`shared` y la llamada interna `claimed`. Merge y despliegue. Variable `CLAIM_BASE_URL`.
3. **Gateway:** comprobar que la ruta pública de Pets cubre `/api/pets/claims/**`.
4. **Cloud Scheduler:** crear el job que llama al purge de Pets (a mano, en el proyecto nuevo de GCP).
5. **Frontend:** formulario del panel (sin número de documento), estado de reclamo y reenvío de invitación; pantallas `/claim/:token` en la app del dueño, con el **aviso de datos personales** antes de aceptar (Ley 1581): la clínica conserva nombre y contacto, y puede revocarse.
6. **Prueba de punta a punta** (sección 13).

## 13. Prueba de punta a punta

1. Con token de clínica: registrar un paciente sin app y comprobar `claimStatus: UNCLAIMED`.
2. `access` (Medical) y `shared` (Calendar) responden que sí para esa mascota.
3. Generar la invitación y comprobar `INVITED` y el enlace.
4. Con la cuenta de un dueño: vista previa y aceptar. La mascota aparece en su lista.
5. Comprobar `CLAIMED`, que el contacto ya no aparece y que el dueño aparece como cliente de la clínica.
6. El dueño revoca la mascota: `access` y `shared` pasan a `false`.
7. Negativas: token usado, token vencido, token de otra mascota, un segundo usuario intentando reclamar la misma mascota, y una mascota sin dueño que no aparece en la lista de nadie.
8. Medical: abrir y crear un registro clínico en una mascota sin dueño, para comprobar que sus llamadas a Pets no se rompen.

## 14. Fuera de alcance

Correo de invitación, número de documento, vinculación por coincidencia de datos, eventos de Pub/Sub (`EVENTS_ENABLED` sigue apagado) y cambios en Medical y Calendar.
