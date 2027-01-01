# Study mailbox

A small private service that lets the Claude app (with your own subscription)
read your study file and suggest sessions to My Companion. It runs on your own
free Cloudflare account. Nobody else's server is involved.

What it holds: courses, lessons, skills, planned study sessions, the study
file, and how many minutes each day is already planned. Never money, worship,
gym, or the titles of anything else. What Claude suggests changes nothing until
you accept it in the app.

## Set it up

1. In the app: **Sections → Chat → Links and keys → Set it up**, then **Copy the password**.
2. Put the service on Cloudflare, one of two ways:
   - On the phone: open
     [Deploy to Cloudflare](https://deploy.workers.cloudflare.com/?url=https://github.com/OmarAhmed03/pocketledger/tree/main/mailbox),
     sign in, and paste the password in `OWNER_KEY`. (Works once this folder is on `main`.)
   - On a computer with Node 22, in this folder: `npm ci`, `npx wrangler login`,
     `npx wrangler secret put OWNER_KEY` (paste the password), `npm run deploy`.
3. Cloudflare shows an address ending in `workers.dev`. Paste it in the app and tap **Connect**.
4. In the app, tap **Copy the address for Claude**. On claude.ai (web or desktop),
   open **Settings → Connectors → Add custom connector** and paste it.
5. Claude opens a page that asks for a code. Get one from **Show a sign-in code** in the app.

The connector then works in Claude on the phone too. Ask, for example:
"Read my study file and suggest this week's sessions."

## Turn it off

**Disconnect** in the app empties the mailbox and signs Claude out. To remove
the service itself, delete the `companion-mailbox` Worker in Cloudflare.

## Develop

`npm ci && npm run typecheck && npm test`. The tests run the real Worker locally.
