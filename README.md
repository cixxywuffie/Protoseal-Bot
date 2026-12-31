# ProtoSeal

ProtoSeal is a consent-focused Discord bot for restraint-themed roleplay. It is built with Java, Spring Boot and Discord4J, and uses slash commands to manage restraints, locks, consent preferences and safety actions.

Created by [CixtroWolf](https://bsky.app/profile/bsky.cixtrowolf.com).

> [!IMPORTANT]
> ProtoSeal is intended for consenting adults and fictional roleplay. Server rules, moderation and clear communication between participants remain essential. `/safeword` is always available to clear a user's restraint state and reset their consent.

## Features

- Fourteen persistent restraint and roleplay-state categories, many with expanded MuzzledFox-inspired types.
- Global locks using padlocks, glue, sewing, tape, fixed-duration timelocks or an irreversible permalock.
- Active timelocks expire automatically and survive bot restarts.
- Permalocks and active timelocks can only be cleared early through `/safeword`.
- Newly applied restraints inherit an active lock.
- Active mitts prevent applying, changing or removing any other restraint until the mitts are removed,
  except for gag changes, `/confine` and `/encase` explicitly allowed during a toy suit.
- Confirmed toy suit presets temporarily replace all restraint states and restore them on normal removal.
- Per-server consent preferences.
- Owner invitations that must be accepted by the invited user through DM.
- Administrator-only consent reset tools.
- Per-server blacklist for disabling the bot in selected NSFW channels.
- Persistent state using H2 locally and MariaDB in containerized environments.
- Discord embeds for restraint status.
- Optional, server-enabled gag speech effects using Discord webhooks.

## Consent modes

| Mode | Behaviour |
| --- | --- |
| `ask` | The user manages their own restraints. Other members may request restraint, lock and timelock changes, which apply only after the user accepts each one. This is the default. |
| `exposed` | Other server members can apply restraints and locks to the user. |
| `public` | Other members can apply and remove restraints and locks. The user can add restraints to free zones but cannot remove or replace active ones (name tags excepted); `/safeword` remains available. |
| `owner` | Only an owner explicitly invited and accepted by the user can manage their restraints. |
| `disabled` | Restraint interactions are disabled. The user can still use `/safeword`. |

Users cannot change their consent mode, accept a pending owner invitation, or reset their own consent with
`/consentreset` while they have active restraints (name tags excepted). `/safeword` clears the restraints
and resets consent to `ask`.

Consent is scoped to each Discord server. Administrators can use `/consentreset` to restore another user's consent to `ask` if moderation intervention is required.

## Commands

### Restraints

| Command | Parameters | Purpose |
| --- | --- | --- |
| `/armcuffs` | `target`, `type` | Change arm restraints, including armbinders, cuffs, belts and restrictive arm positions. |
| `/legcuffs` | `target`, `type` | Change leg restraints, including cuffs, hobbles, spreader bars and hogties. |
| `/gag` | `target`, `type`, `intensity` | Apply or remove a gag and optionally save its speech intensity. |
| `/hood` | `target`, `type` | Apply or remove deprivation, bondage, animal-themed and other hoods. |
| `/straitjacket` | `target`, `type` | Change straitjacket straps and sleeve configurations. |
| `/suits` | `target`, `type` | Apply or remove latex, plush, animal, drone, sack and other restraint suits. |
| `/toysuit` | `target`, `action`, `rank`, `minutes` | Apply an Alpha, Beta or Omega toy suit with confirmation and optional timelock, or remove it and restore previous restraints. |
| `/mitts` | `target`, `type` | Apply ball mittens, puppy paws, horse or cow hooves, and ducky mitts. |
| `/chastity` | `target`, `type` | Apply a cage, belt, null-bulge or udder-style restraint. |
| `/blindfold` | `target`, `type` | Apply leather, bandage, goggles, paneled or opaque-contact blindfolds. |
| `/collar` | `target`, `type` | Apply or remove leather, latex, rubber, chain and iron collars. |
| `/confine` | `target`, `type` | Confine a user in a cell, padded room, sack, circle or pit. |
| `/encase` | `target`, `type` | Encase a user as a mummy or in a gibbet, rubber, glass, cage, vacbed, cement and other forms. |
| `/nametag` | `target`, `label` | Set a label shown only in `/rdstatus`; omit `label` to remove it. This never changes the Discord nickname. |
| `/leash` | `target`, `action` | Attach a leash held by the command user or remove the active leash. |

### Management and safety

| Command | Purpose |
| --- | --- |
| `/about` | Show information about ProtoSeal, its author and source code. |
| `/donate` | Show the configured page for supporting ProtoSeal development. |
| `/lock` | Apply or remove a lock across all active restraints. |
| `/timelock` | Lock all of a user's active restraints for 1 minute to 30 days. |
| `/rdstatus` | Display a user's consent, active restraints and lock status. |
| `/consent` | Configure the user's consent mode. |
| `/safeword` | Clear the user's restraints and reset consent to `ask` for the current server. |
| `/help` | Show public commands. |
| `/adminhelp` | Show administrator commands. |
| `/consentreset` | Reset a user's consent to `ask` (administrator only). |
| `/channelconfig` | Configure allowed bot channels (administrator only). |

ProtoSeal allows commands only in Discord text channels marked as age-restricted (NSFW).
Administrators can use `/channelconfig block` and `unblock` to maintain a blacklist of NSFW channels
where the bot must remain unavailable. `/channelconfig list` shows that blacklist and `clear` removes
it. The NSFW status is checked dynamically, so changing it in Discord immediately updates the filter.
`/channelconfig` and the safety command `/safeword` remain available outside NSFW channels so that
configuration and safety actions cannot become unreachable.

### Toy suits

`/toysuit target:@user action:Apply rank:Alpha` shows a confirmation before applying the preset.
Alpha uses a toy suit, ballgag, drone hood, default mitts and rubber collar. Beta also adds front
cuffs and taut leg cuffs; Omega instead adds an armbinder and spreader bar. All ranks also apply a
null-bulge chastity restraint. Any previous chastity state is saved and restored when the Toy Suit is
removed or expires. The separate `Toy suit` choice in `/suits` remains an ordinary single-zone suit.

The confirmation lists the effects. In `ask` mode the target's confirmation is the consent request;
otherwise the requester confirms and normal consent rules apply. Requests expire after five minutes.
Activation is rejected when an active restraint is locked. The previous restraint states and gag
intensity are saved persistently and restored on normal removal. Reapplying the same rank does nothing;
remove an active suit before choosing another rank. After successful confirmation, the transformation
or release is posted publicly in the channel where the command was requested; the confirmation itself remains private.
Cancelling an activation request posts an escape message in the original channel and leaves restraints unchanged.

Optionally set `minutes` on activation to between 1 and 43200 (30 days). The timelock starts on
confirmation, prevents normal early removal by anyone, and automatically restores the saved state
when it expires. `/safeword` still clears everything immediately without restoration. Expiry is
persisted across restarts and checked every five seconds when the bot is running; `/rdstatus` shows
**Timed toy suit lock** and its expiry under lock status.
Omit `minutes` for an indefinite toy suit that an authorized person can remove normally.

While a toy suit is active, `/confine` and `/encase` can be applied, changed or removed, subject
to normal consent. Their previous states are restored on normal toy suit removal, replacing any changes
made while it was active. Other individual restraint changes are blocked except changing the gag type
or intensity; the gag cannot be removed. Lock and timelock changes are also blocked in this first
version. `/rdstatus` shows **Toy suit lock** for an indefinite suit. An authorized person
other than the wearer can request normal removal, subject to consent.
`/safeword` clears all current restraints and discards the saved snapshot without restoring it.

### Gag speech effect

The effect is **off by default** for each server. An administrator can enable it with
`/channelconfig gag-effect enabled:true` and disable it with `enabled:false`; `/channelconfig list`
shows its current status. It only processes ordinary messages in unblocked NSFW text channels.

`/gag target:@user type:Ball gag intensity:strong` sets both the gag and a saved intensity preference.
Available preferences are `default`, `none`, `light`, `medium`, `strong` and `extreme`. When omitted,
the existing preference is retained (new users default to `default`). Omitting `type` still selects
Ball gag. Changing another user's preference follows the same consent rules as changing their gag,
including approval in `ask` mode. Locked gags cannot be changed. The preference remains after removing
the gag or using `/safeword`, and is shown in `/rdstatus`.

With `default`, bit and ring gags use `light`; ball gag, wire muzzle and pacifier gag use `medium`;
sock, panel and inflatable gags use `strong`; tape and leather muzzle use `extreme`. Reindeer muzzle
is special: it replaces the text with a reindeer sound regardless of the saved preference, including
`none`. Removing the gag stops the effect.
Normal speech uses deterministic character substitutions: `light` maps `l`, `r`, `s` and `z` to `n`
and `t` to `f`; `medium` applies the stronger mapping to consonants while retaining vowels.
`strong` also substitutes `a` and `o`, while `extreme` substitutes all vowels. These are stylized
letter substitutions, not phonetic transcription. The transformer preserves
case, message length, URLs, mentions, custom emoji and code blocks. It currently substitutes only
ASCII letters, so text containing no transformable letters may remain unchanged.
Prefix a message with `/>` (for example, `/> hello`) to send it through the webhook without speech
transformation; the prefix and one following space are removed. A prefix-only message is left untouched.

The bot posts a replacement with the author's display name and avatar using a bot-owned webhook, with
mentions and link previews suppressed, then deletes the original only after Discord confirms publication.
For two minutes, anyone who can react in the channel can use 👁️ to reveal the original text publicly
in an embed on the replacement, and the original author can use 💣 to delete the replacement,
whether or not the text has been revealed. The deletion reaction expires after two minutes and does
not work after a restart; the reaction may remain visible in that case. The bot keeps the original
only in a bounded in-memory cache for up to two minutes; a restart loses it. Once revealed, anyone in
the channel can use 🙈 to hide and remove the original embed. It can be revealed again with 👁️ until
the original two-minute window expires; the window does not restart. Hiding is also limited to that
window and does not work after a restart; control reactions may remain visible but inactive after a
restart. After expiry, the embed remains in its last state until the webhook message is deleted;
an action started before the deadline may finish afterward.
Link previews may also become visible while the embed is revealed because Discord's embed
suppression is lifted; hiding suppresses them again.
Message text is not logged or persisted by ProtoSeal, while author and message IDs are logged for
moderation. Messages
with attachments, embeds, replies, stickers, polls, components, voice messages or threads are not
replaced. If publication or permissions fail, the original is retained; if deletion fails after
publication, both messages may remain. To limit concurrent operations, a message arriving while another
message in the same channel is being processed is left unchanged. The bot checks for edits before
publication and deletion, but Discord does not offer an atomic replace operation.

If adding either temporary control reaction fails, the original is retained and the bot attempts to remove the
replacement. The bot removes all 👁️ reactions after reveal, all 🙈 reactions after hiding, and
all three control reactions at expiry, including those added by other members. Hiding also cleans up
any remaining 👁️ reactions;
if the original is still available, the bot adds 👁️ again. Unrelated reactions are left untouched.

The operator must enable the privileged **Message Content Intent** in the Discord Developer Portal;
Discord's verification requirements may apply to larger bots. In enabled channels, the bot requires
View Channel, Read Message History, Send Messages, Add Reactions, Manage Messages and Manage Webhooks.
Do not enable the feature before informing members that their messages can be replaced and revealed.

### Donations

The `/donate` command displays an optional HTTPS donation page configured by the instance operator.
Optionally set `DONATION_URL` before starting ProtoSeal:

```powershell
$env:DONATION_URL="https://ko-fi.com/your-page"
```

For Compose deployments, set `DONATION_URL` in the `.env` file. Donations are optional, help cover
hosting and development costs, and do not grant any additional bot permissions or features.

## Requirements

- Java 21 for direct execution, or Podman with Compose
- A Discord application and bot token
- Maven is optional because the Maven Wrapper is included

## Discord setup

1. Create an application in the [Discord Developer Portal](https://discord.com/developers/applications).
2. Add a bot to the application and generate a token.
3. Invite the bot to your server with the `bot` and `applications.commands` scopes.
4. Give it permission to send messages, embeds and direct messages required by your server configuration.

Never commit the bot token to Git. ProtoSeal reads it from the `BOT_TOKEN` environment variable.

## Running locally

Clone the repository and set the token in your shell. When no active profile is supplied, Spring uses
the `local` profile and stores data in the file-based H2 database.

PowerShell:

```powershell
$env:BOT_TOKEN="your-discord-bot-token"
.\mvnw.cmd spring-boot:run
```

Linux or macOS:

```bash
export BOT_TOKEN="your-discord-bot-token"
./mvnw spring-boot:run
```

Slash-command manifests from `src/main/resources/commands` are registered globally when the bot starts. Discord may take some time to propagate global command changes.

### Environment configuration

Docker Compose injects deployment values from `.env` into the ProtoSeal container. Copy `.env.example`
to `.env` and keep the resulting file outside version control. Compose requires `BOT_TOKEN`, `DB_NAME`,
`DB_URL`, `DB_USERNAME`, `DB_PASSWORD` and `DB_ROOT_PASSWORD`; it does not provide fallback credentials.
`DB_URL` uses `mariadb` as its host because that is the database service name on the internal Compose
network. If `DB_NAME` changes, update the database name at the end of `DB_URL` as well.

| Variable | Default | Purpose |
| --- | --- | --- |
| `BOT_TOKEN` | Required | Discord bot token. |
| `DONATION_URL` | Empty | Optional HTTPS donation page used by `/donate`. |
| `APP_NAME` | `ProtoSeal` | Spring application name. |
| `SPRING_PROFILES_ACTIVE` | `development` | Active Spring profile. |
| `DB_NAME` | Required by Compose | MariaDB database created by Compose. |
| `DB_URL` | Required by Compose | JDBC URL; the example uses `jdbc:mariadb://mariadb:3306/protoseal_dev`. |
| `DB_USERNAME` | Required by Compose | Application and MariaDB username. |
| `DB_PASSWORD` | Required by Compose | Application database password. |
| `DB_ROOT_PASSWORD` | Required by Compose | MariaDB administrative password. |
| `JPA_DDL_AUTO` | `update` | Hibernate schema policy for development. |
| `HIBERNATE_JDBC_TIME_ZONE` | `UTC` | JDBC time zone used by Hibernate. |
| `APP_LOG_LEVEL` | `INFO` | ProtoSeal application log level. |
| `JAVA_TOOL_OPTIONS` | `-XX:MaxRAMPercentage=75.0` | JVM options applied inside the bot container. |

## Local database

Development data is stored in an H2 database under `data/`. This directory is ignored by Git, so local test data is not uploaded to the repository.

The current configuration is intended for development. A production deployment should use an external database, backups, restricted credentials and schema migrations.
On startup, legacy MITTS level 1 rows named `default` are renamed to `ball`; the update is idempotent and preserves their restraint state.

## Podman and MariaDB

The default Compose stack runs ProtoSeal with the `development` Spring profile and a MariaDB container. The image is OCI-compatible, so the same files can also be used with Docker on a future server.

On Windows, initialize the Podman virtual machine once and start it before using containers:

```powershell
podman machine init
podman machine start
```

If a Podman machine already exists, only `podman machine start` is required.

```bash
cp .env.example .env
# Edit .env and add the Discord token and database passwords.
podman compose up --build -d
podman compose logs -f protoseal
```

Stop the stack with `podman compose down`. MariaDB data remains in the `mariadb-data` named volume. Use `podman compose down -v` only when you intentionally want to delete that database.

The image can also be built without Compose:

```bash
podman build -t protoseal:dev .
```

The Dockerfile accepts `PROTOSEAL_VERSION`, defaulting to `development`. It writes
`src/main/resources/protoseal-version.txt` during the build, so the Spring Boot jar contains
`BOOT-INF/classes/protoseal-version.txt`. A release build supplies the exact tag, including `v`:

```bash
podman build --build-arg PROTOSEAL_VERSION=v1.2.3 -t protoseal:v1.2.3 .
```

This is build-time metadata, not a runtime environment variable or the Maven artifact version.
The application version reader loads `protoseal-version.txt` from the classpath and treats a
missing resource as development; direct Maven builds do not generate this file.

Available Spring profiles:

| Profile | Database | Intended use |
| --- | --- | --- |
| `local` (default) | Local file-based H2 | IntelliJ and individual local development |
| `development` | MariaDB | Shared development server or Compose |
| `production` | MariaDB | Production container with externally supplied secrets |

For production, run the image with `SPRING_PROFILES_ACTIVE=production` and provide at least `BOT_TOKEN`
and `DB_PASSWORD`. By default, the profile connects to the `mariadb` service from Compose using the
`protoseal_dev` database and `protoseal` user. Set `DB_URL` and, when needed, `DB_USERNAME` in `.env`
to use an external MariaDB instance instead. The production profile currently defaults `JPA_DDL_AUTO`
to `update`; move to versioned migrations and set it to `validate` before a public launch.
Databases created before the `public` consent mode have a check constraint that rejects it. ProtoSeal
removes that constraint at startup, so the database user needs `ALTER` permission for that first start.
The former `self_only` mode no longer exists: saved `self_only` settings are converted to `ask` at startup.
The Toy Suit timelock adds nullable `duration_minutes` to `toy_suit_requests` and nullable
`expires_at` and `channel_id` to `toy_suit_sessions`; installations using `validate` or `none` need a
schema migration before upgrading. Existing sessions without an expiry remain indefinite. Existing
timed sessions without a saved channel will still expire and restore, but cannot post the release message.

## Tests

Run the complete test suite with:

```powershell
.\mvnw.cmd test
```

On Linux or macOS:

```bash
./mvnw test
```

The suite covers consent authorization, owner invitations, lock propagation, restraint persistence, database conversions and Discord command manifests.
CI uses Java 21 and `./mvnw --batch-mode --no-transfer-progress verify`, including tests and packaging.
Tests use test configuration and H2, not the development/production MariaDB volume; they do not
require a live Discord connection, a real bot token, SSH secrets or GHCR credentials.
For interactive development testing, use a separate Discord application/server and separate
database credentials; never reuse production data or tokens.

## CI/CD with GitHub Actions

The public CI workflow in `.github/workflows/tests.yml` runs the Maven test suite for pull requests to
`main`. It has read-only repository permissions and receives no deployment secrets, making it safe for
contributions to a public repository.

For pushes to `develop`, `.github/workflows/deploy.yml` validates the branch and runs the same Maven
verification before deployment. Only if those jobs succeed does its deployment job connect to the
development server over SSH, switch to the selected commit in a detached checkout and rebuild the
Compose services. It can also be started manually from the Actions tab: enter the desired `develop` or
`feature/*` branch in the `branch` field, then choose an action. `test-only` validates the selected
branch without contacting the server, while `deploy` runs the same mandatory tests and then deploys
the exact resolved commit. Pushes to `develop` continue to test and deploy automatically.

Production releases and deployments are deliberately separate. Start `.github/workflows/release.yml`
manually from `main`, enter a semantic tag name such as `v1.2.3` in `tag_name`, and run it to validate,
test the dispatch SHA, reserve an annotated Git tag, build and publish
`ghcr.io/<owner>/<repository>:v1.2.3`, and only then publish the GitHub Release with the image digest.
The repository path is lowercase. Tests and the Docker build both check out the same immutable SHA,
even if `main` advances while the run is executing. The image embeds the exact tag via
`PROTOSEAL_VERSION` and carries OCI source, revision and version labels.
No `latest` tag is updated, and publication does not rely on tag/release events emitted by
`GITHUB_TOKEN` starting another workflow.
Historical GitHub Releases may have no GHCR image. They remain valid historical releases, but an
image must not be assumed to exist merely because a release/tag exists. This workflow does not
backfill or modify them; publish a new unused version to obtain a versioned image.

When that version is ready to deploy, start
`.github/workflows/deploy-production.yml` manually from `main` and enter the existing tag. It resolves
and validates the tag, checks out and tests exactly that version, and only then deploys its commit. A
successful development deployment can therefore never promote itself to production. Both deployment
workflows leave the server's `.env` file and the `mariadb-data` volume untouched.

### GHCR installation and publication

Enable Actions and allow this workflow's `GITHUB_TOKEN` to write repository contents and packages.
Only the publication job requests `contents: write` and `packages: write`; validation and tests
retain `contents: read`. No personal access token or SSH secret is needed for release publication.
If the GHCR package already exists, grant this repository Actions access to it under package
settings. New packages may be private; explicitly set public visibility if anonymous pulls are desired.

Download the published image using Docker or Podman:

```bash
docker pull ghcr.io/<owner>/<repository>:v1.2.3
# Prefer the immutable digest recorded in the GitHub Release:
docker pull ghcr.io/<owner>/<repository>@sha256:<digest>
```

For a private package, authenticate with `docker login ghcr.io` using a token with `read:packages`
and appropriate package access; pass the token via `--password-stdin`, not a command-line argument.
Run the image with the environment and MariaDB configuration described above. Compose currently
builds from source, so using the downloaded image requires a local Compose override replacing the
bot's build configuration with `image: ghcr.io/<owner>/<repository>@sha256:<digest>` and starting
without `--build`. Do not remove the database volume. The existing production deployment workflow
continues to rebuild its tested Git tag; it does not automatically consume GHCR or pass the version
build argument, so that source-built container retains the `development` metadata default.

### Recovery and ownership

Release runs are serialized. Annotated Git tags, image labels and release notes record the workflow
run ID and validated SHA. Use **Re-run all jobs** on the original run after a partial failure:
an owned tag is reused, an already published owned image is verified and not rebuilt, and an owned
release referencing the same image digest is left unchanged. A failure after reserving the Git tag
may leave that tag without an image/release; a failure after uploading by digest may leave untagged
GHCR content; a failure after image publication may leave an image without a GitHub Release.
These states are recoverable by rerunning the same run.

A fresh manual dispatch has a different run ID and cannot adopt even an identical version/SHA
from another run. Existing unrelated tags, images or releases cause a failure, never a force push,
image retag or release edit. Authentication, registry and API failures also stop publication.
An owned release with a missing image/tag, or inconsistent metadata, requires manual investigation;
do not delete or replace artifacts merely to bypass ownership checks.

The image is uploaded by digest first, then the version tag is checked again immediately before
assignment. For a first package publication, GHCR may reject the preliminary pull-token request with
HTTP 403. That response is **not** treated as proof that the package/tag is absent: the workflow may
only attempt an authenticated upload by immutable digest, which cannot replace a version tag.
Successful upload establishes package access; the workflow then requests a pull token again and
requires an actual HTTP 404 manifest response before assigning the version tag. If push authorization
fails, the second token request fails, or a tag already exists, publication stops without creating a
GitHub Release. An existing owned release never uses this bootstrap path.

GHCR does not offer an atomic create-only tag operation: the workflow concurrency lock
serializes these runs, but cannot exclude an external publisher racing the final check. Restrict
package write access to this release workflow and coordinate all other publishers; do not grant
other workflows/tokens permission to reuse release tags.

Before enabling deployment:

1. On each server, clone the repository, create its environment-specific `.env`, and verify that
   `docker compose up --build -d` works for the deployment user.
2. Give that user read access to the GitHub repository and permission to run Docker without an
   interactive password prompt.
3. Create GitHub environments named `development` and `production` under **Settings > Environments**.
   Configure a required reviewer for `production` to protect production deployments; the release
   publication workflow does not use that environment.
4. Add the following secrets separately to each environment. The names stay the same while their
   values point to the corresponding server:

| Secret | Value |
| --- | --- |
| `DEPLOY_HOST` | Server hostname or IP address. |
| `DEPLOY_PORT` | SSH port; use `22` for the default. |
| `DEPLOY_USER` | Restricted server user that owns the checkout. |
| `DEPLOY_PATH` | Absolute path to the repository on the server. |
| `SSH_PRIVATE_KEY` | Private key dedicated to GitHub Actions. Add its public key to the server user's `~/.ssh/authorized_keys`. |
| `SSH_KNOWN_HOSTS` | Verified server host-key line, obtained from a trusted machine with `ssh-keyscan -H -p PORT HOST`. |

Keep the server checkouts free of local code changes. Both deployments use a detached checkout of the
commit resolved and tested by their workflow, preventing a branch update during execution from
silently selecting a later, untested commit. A failed
test prevents its corresponding deployment, and deployments to each environment are serialized
independently. Create versions through **🏷️ Create version** using an unused `vMAJOR.MINOR.PATCH` value.
Deploy them separately through **🚀 Deploy production** by providing an existing tag from `main`.
Wait until the release workflow has completed image and GitHub Release publication before deploying;
tag reservation alone does not mean publication succeeded.
If the server-side Docker build fails, Compose leaves the currently running containers in place and
reports the failed deployment.

## Logging

ProtoSeal writes structured command lifecycle and domain events to standard output. The default application log level is `INFO`; set `APP_LOG_LEVEL=DEBUG` to include command reception and status-query diagnostics. Logs include Discord identifiers and outcomes for correlation, but never owner-invitation tokens or message contents.

## Project structure

```text
src/main/java/com/cixtrowolf/protoseal/
├── commands/       Slash-command handlers
├── listeners/      Discord interaction listeners and command registration
├── model/          Restraint domain model
└── persistence/    Consent and restraint persistence modules

src/main/resources/
├── commands/       Discord slash-command manifests
└── application.properties
```

## Production status

ProtoSeal is currently under active development. Before operating a public instance, add production database configuration, secret management, monitoring, backups, rate-limit handling and a documented moderation policy.

## License

ProtoSeal is licensed under the [GNU Affero General Public License v3.0](LICENSE). If you modify the bot and make it available to users over a network, the AGPL requires that those users can obtain the corresponding source code under the same license.
