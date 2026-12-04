const root = "https://firestore.googleapis.com/v1/projects/mirror-walk/databases/default/documents";
const postId = location.pathname.match(/^\/p\/([A-Za-z0-9_-]{1,160})\/?$/)?.[1];
const element = id => document.getElementById(id);
const set = (id, text) => { element(id).textContent = text; };

async function readDocument(path) {
  const response = await fetch(root + "/" + path, { cache: "no-store", credentials: "omit" });
  if (response.status === 403 || response.status === 404) return null;
  if (!response.ok) throw new Error("Firestore request failed");
  return (await response.json()).fields ?? {};
}

function number(fields, key) {
  return Number(fields[key]?.integerValue ?? fields[key]?.doubleValue ?? 0);
}

function time(seconds) {
  const rounded = Math.max(0, Math.round(seconds));
  return Math.floor(rounded / 60) + ":" + String(rounded % 60).padStart(2, "0");
}

function image(id, bytes) {
  const kind = bytes?.startsWith("iVBORw0KGgo") ? "png" : bytes?.startsWith("/9j/") ? "jpeg" : "";
  if (!kind || !/^[A-Za-z0-9+/=]+$/.test(bytes)) return;
  const img = element(id);
  img.addEventListener("error", () => { img.hidden = true; }, { once: true });
  img.src = "data:image/" + kind + ";base64," + bytes;
  img.hidden = false;
}

async function render() {
  const fields = postId ? await readDocument("webShares/" + postId) : null;
  if (!fields) {
    set("status", "This run is unavailable on the web. It may have been deleted, shared privately, or not shared from the latest app.");
    return;
  }
  const author = fields.authorDisplayName?.stringValue ?? "";
  const username = fields.authorUsername?.stringValue ?? "";
  const caption = fields.caption?.stringValue ?? "";
  set("author", username ? author + " · @" + username : author);
  set("title", caption.trim().split(/\r?\n/, 1)[0] || "Shared run");
  set("caption", caption);
  element("caption").hidden = !caption.trim();
  set("distance", (number(fields, "distanceMeters") / 1000).toFixed(2) + " km");
  set("time", time(number(fields, "durationMillis") / 1000));
  const pace = number(fields, "averagePaceSecondsPerKm");
  set("pace", pace > 0 ? time(pace) + " /km" : "—");
  image("route", fields.routeThumbnailBase64?.stringValue);
  element("post").hidden = false;
  element("status").hidden = true;
  if (number(fields, "photoCount") > 0) {
    try {
      const postPath = "posts/" + postId;
      const small = await readDocument(postPath + "/photoThumbnails/00");
      const full = small?.thumbnail ? null : await readDocument(postPath + "/photos/00");
      image("photo", small?.thumbnail?.bytesValue ?? full?.thumbnail?.bytesValue ?? full?.image?.bytesValue);
    } catch {
      // Keep the route and post visible if the optional photo fails to load.
    }
  }
}

render().catch(() => set("status", "Couldn’t load this run. Check your connection and try again."));
