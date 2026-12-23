# Nightjar relay

Passes play, pause, seek and chat messages between the members of a party. Video never goes through it.
Only the host of a party needs a relay. Guests just paste the invite.

## Set it up

[![Deploy to Cloudflare](https://deploy.workers.cloudflare.com/button)](https://deploy.workers.cloudflare.com/?url=https://github.com/flixclusiveorg/flx-providers/tree/main/providers/Nightjar/relay)

1. Press the button and sign in to Cloudflare any way you like. A free account is enough.
   Follow the steps. It may ask you to connect a Git account to hold a copy of the relay.
2. Copy the address of the new Worker, such as `nightjar-relay.your-name.workers.dev`.
3. In Flixclusive, open the Nightjar settings and paste it into **Relay address**.

Or, from this folder: `npm install`, `npx wrangler login`, `npm run deploy`.
A new Cloudflare account first has to pick its `workers.dev` name, under **Workers & Pages** in the dashboard.

## Cost

It runs on the Workers Free plan, which allows
[100,000 requests a day](https://developers.cloudflare.com/durable-objects/platform/pricing/).
Past that, parties stop working until 00:00 UTC. Cloudflare does not charge you unless you move to a paid plan.

## Privacy

- Chat and reactions are passed on, never stored.
- If the host turns on link sharing, their stream and subtitle links go only to guests who play them. They are never stored.
- A room keeps member names, the title and the position. It is deleted five minutes after everyone has gone.
- Anyone with an invite knows your relay address, and could create rooms on it. To stop that, delete the Worker
  or deploy it under another name.

## Develop

```bash
npm test                                      # room rules
npm run dev                                   # local relay on port 8787
node scripts/live.js                          # checks the local relay
node scripts/live.js wss://your-relay.example # checks a deployed one
```
