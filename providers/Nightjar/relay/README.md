# Nightjar relay

Passes play, pause, seek and chat messages between the members of a party, and lets guests watch in a browser.
Only the host of a party needs a relay. Guests just open the invite, or paste it in the app.

## Set it up

[![Deploy to Cloudflare](https://deploy.workers.cloudflare.com/button)](https://deploy.workers.cloudflare.com/?url=https://github.com/flixclusiveorg/flx-providers/tree/main/providers/Nightjar/relay)

1. Press the button and sign in to Cloudflare any way you like. A free account is enough.
   Follow the steps. It may ask you to connect a Git account to hold a copy of the relay.
2. Copy the address of the new Worker, such as `nightjar-relay.your-name.workers.dev`.
3. In Flixclusive, open the Nightjar settings and paste it into **Relay address**.

Or, from this folder: `npm install`, `npx wrangler login`, `npm run deploy`.
A new Cloudflare account first has to pick its `workers.dev` name, under **Workers & Pages** in the dashboard.

### Update it

A relay from before version 0.0.2 has no page for browsers. Its address shows a line of code instead.

- If Cloudflare made a copy of the relay on your Git account, replace the files there with the ones in this folder.
  Cloudflare then deploys it by itself.
- Or, from this folder: `npm install`, `npx wrangler login`, `npm run deploy`. This keeps the address.

## Watching in a browser

The invite is a link. It opens a page with the video, the chat and the members. Before joining, it shows the host's name,
the title and how many people are there.

- **Share my stream link** turns on by itself when a guest joins from a browser. The host can turn it off again.
- Anyone with the invite can join this way, so the host SHOULD only send it to people they trust with the link.
- The browser plays the link directly when it can. When it cannot, the relay fetches the video and passes it on. That happens
  when a stream needs special headers, does not allow other sites, or is not `https`.
- A browser guest cannot host, or pick what to watch.
- It works on a phone as well as on a computer.
- The title at the top of the chat opens its details, which come from the host's app. The guest's browser loads the pictures itself.
- It starts with subtitles in the browser's language, or the first ones. The guest can change them in the player.
- Some sites refuse to send subtitles to the relay. The host's app then fetches the one the guest picks, and sends it.
- A new title starts once everyone in the room has it open, or after 15 seconds.
- Browsers play at up to twice the normal speed. Past that, a guest falls behind and jumps ahead now and then.

Some links still do not play, and the page says so: those that only work on the host's network, those on a bare IP address,
those with DRM, and those whose server blocks Cloudflare.

## Cost

It runs on the Workers Free plan, which allows
[100,000 requests a day](https://developers.cloudflare.com/durable-objects/platform/pricing/).
Past that, parties stop working until 00:00 UTC. Cloudflare does not charge you unless you move to a paid plan.

Only video that passes through the relay uses much of it. Per guest, that is about 1,200 requests for a two-hour HLS stream,
or 125 for each GB of an MKV or MP4 file.

Cloudflare [restricts video](https://www.cloudflare.com/service-specific-terms-application-services/) on its free CDN. Its terms
for Workers do not mention it, but do not clearly allow it either. There is a small risk that it limits your account.

## Privacy

- Chat and reactions are passed on, never stored.
- When link sharing is on, their stream and subtitle links go only to guests who play them. They are never stored.
- Video and subtitles for browser guests can pass through the relay. They are never stored.
- A room keeps member names, the title and the position. It is deleted five minutes after everyone has gone.
- Anyone with an invite can see the host's name and the title without joining.
- Anyone with an invite knows your relay address, and could create rooms on it and pass video through it. To stop that,
  delete the Worker or deploy it under another name.

## Develop

```bash
npm test                                      # room rules, video route, sync
npm run dev                                   # local relay on port 8787
node scripts/live.js                          # checks the local relay
node scripts/live.js wss://your-relay.example # checks a deployed one
```
