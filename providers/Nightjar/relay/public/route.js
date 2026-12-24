/** Keeps the host and path in place, so relative addresses inside a playlist still work. */
export function relayPath(pass, address, kind = "stream") {
  const { protocol, host, pathname, search } = new URL(address);
  return `/${kind}/${pass}/${protocol.slice(0, -1)}/${host}${pathname}${search}`;
}
