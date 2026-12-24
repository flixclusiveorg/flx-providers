/**
 * The relay's address for a file on another server. It keeps the host and path in place,
 * so relative addresses inside a playlist still lead to the right file.
 */
export function relayPath(pass, address, kind = "stream") {
  const { protocol, host, pathname, search } = new URL(address);
  return `/${kind}/${pass}/${protocol.slice(0, -1)}/${host}${pathname}${search}`;
}
