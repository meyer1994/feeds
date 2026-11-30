// Shared Alpine component for /sidebyside and /merged.
// Channels live in the URL (?twitch=xqc&kick=sxb, in order) so boards can be shared and switched
// between layouts. Players are rendered with a keyed x-for, so adding or removing a channel leaves
// the other players' iframes (and playback) alone.
// One SSE connection carries every channel; each event is named after its channel id (twitch:xqc).
// Chat HTML is rendered by the server and inserted directly, outside Alpine's reactivity.

const LABELS = { twitch: "Twitch", kick: "Kick" };
const NAME = /^[a-z0-9_-]{1,50}$/;

function playerUrl(source, name) {
  if (source === "twitch") {
    // Twitch's player only loads when "parent" matches this page's hostname.
    const q = new URLSearchParams({ channel: name, parent: location.hostname, muted: "true" });
    return `https://player.twitch.tv/?${q}`;
  }
  return `https://player.kick.com/${encodeURIComponent(name)}?muted=true`;
}

document.addEventListener("alpine:init", () => {
  // merged: true sends every channel's chat to x-ref="chat"; otherwise to [data-chat="<id>"].
  Alpine.data("board", ({ max, merged = false }) => {
    let events = null; // kept out of Alpine's reactive proxy

    return {
      max,
      merged,
      columns: [], // { id, source, name, label, src }
      platform: "twitch",
      channel: "",

      init() {
        for (const [key, value] of new URLSearchParams(location.search)) {
          for (const name of value.split(",")) this.add(key, name);
        }
        // wait for x-for to render the chat lists before connecting
        this.$nextTick(() => {
          this.update();
          // scroll-snap keeps the "add" card in view while columns are inserted before it;
          // start at the first column instead
          this.$refs.strip?.scrollTo({ left: 0 });
        });
      },

      get query() {
        return this.columns.map((c) => `${c.source}=${c.name}`).join("&");
      },

      add(source, name) {
        name = name.trim().toLowerCase();
        const id = `${source}:${name}`;
        if (!LABELS[source] || !NAME.test(name) || this.columns.length >= max) return false;
        if (this.columns.some((c) => c.id === id)) return false;
        this.columns.push({ id, source, name, label: LABELS[source], src: playerUrl(source, name) });
        return true;
      },

      submit() {
        if (this.add(this.platform, this.channel)) {
          this.channel = "";
          this.$nextTick(() => {
            this.update();
            // show the new channel (the last column, just before the "add" card)
            const strip = this.$refs.strip;
            const added = strip?.children[this.columns.length]; // [0] is the x-for <template>
            added?.scrollIntoView({ behavior: "smooth", inline: "start", block: "nearest" });
          });
        }
      },

      remove(id) {
        this.columns = this.columns.filter((c) => c.id !== id);
        this.update();
      },

      chatFor(id) {
        return merged ? this.$refs.chat : this.$root.querySelector(`[data-chat="${id}"]`);
      },

      // Sync URL, title and the single SSE connection with the current channels.
      update() {
        const query = this.query;
        history.replaceState(null, "", query ? `${location.pathname}?${query}` : location.pathname);
        document.title = this.columns.length
          ? `LIVE_CHAT // ${this.columns.map((c) => c.name).join(", ")}`
          : "LIVE_CHAT";

        // Reconnecting replays each channel's last 100 messages, so the chat is cleared first.
        events?.close();
        events = null;
        if (merged) this.$refs.chat.replaceChildren();
        else this.columns.forEach((c) => this.chatFor(c.id)?.replaceChildren());
        if (!this.columns.length) return;

        events = new EventSource(`/events?${query}`);
        const limit = merged ? 200 : 100;
        for (const { id } of this.columns) {
          // stream info: replaces the channel's info line(s)
          events.addEventListener(`info:${id}`, (e) => {
            this.$root.querySelectorAll(`[data-info="${id}"]`).forEach((el) => (el.innerHTML = e.data));
          });
          events.addEventListener(id, (e) => {
            const list = this.chatFor(id);
            if (!list) return;
            list.insertAdjacentHTML("afterbegin", e.data); // newest first
            while (list.children.length > limit) list.lastElementChild.remove();
          });
        }
      },
    };
  });
});
