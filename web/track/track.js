import { createClient } from "https://cdn.jsdelivr.net/npm/@supabase/supabase-js@2.120.0/+esm";

// Text and the language come from ../i18n.js (t and KOD_LANG).
const lang = window.KOD_LANG;

const STEPS = ["scheduled", "on_the_way", "in_progress", "done"];
const $ = (id) => document.getElementById(id);
const dateTime = new Intl.DateTimeFormat(lang, { day: "numeric", month: "short", hour: "numeric", minute: "2-digit" });
const timeOnly = new Intl.DateTimeFormat(lang, { hour: "numeric", minute: "2-digit" });
const dayOnly = new Intl.DateTimeFormat(lang, { day: "numeric", month: "short" });

const token = decodeURIComponent(location.hash.slice(1));
const cfg = window.KOD_CONFIG;

function showInvalid(key) {
  $("loading").hidden = true;
  $("view").hidden = true;
  $("invalid").textContent = t(key);
  $("invalid").hidden = false;
}

function windowText(start, end) {
  if (!start) return "";
  const s = new Date(start);
  if (!end) return dateTime.format(s);
  const e = new Date(end);
  const sameDay = s.toDateString() === e.toDateString();
  return `${dateTime.format(s)} ${t("to")} ${sameDay ? timeOnly.format(e) : dateTime.format(e)}`;
}

function render(data) {
  const { company, job, technician, checklist, signature } = data;
  $("company").textContent = company.name;
  const logo = $("logo");
  if (company.logo_path && cfg?.supabaseUrl) {
    logo.src = `${cfg.supabaseUrl}/storage/v1/object/public/company-logos/${company.logo_path}`;
    logo.hidden = false;
  } else {
    logo.hidden = true;
  }
  const phone = $("phone");
  if (company.phone) {
    phone.href = "tel:" + company.phone.replace(/[^\d+]/g, "");
    phone.textContent = t("call", { phone: company.phone });
    phone.hidden = false;
  } else {
    phone.hidden = true;
  }
  $("title").textContent = job.title;
  $("window").textContent = windowText(job.start, job.end);
  const tech = $("tech");
  tech.hidden = !technician;
  if (technician) tech.textContent = t("technician", { name: String(technician).split(" ")[0] });

  const cancelled = job.status === "cancelled";
  $("cancelled").hidden = !cancelled;
  if (cancelled) $("cancelled").textContent = t("cancelled");
  const steps = $("steps");
  steps.hidden = cancelled;
  steps.replaceChildren();
  const idx = STEPS.indexOf(job.status);
  STEPS.forEach((key, i) => {
    const li = document.createElement("li");
    li.textContent = t(key);
    if (i < idx || job.status === "done") li.className = "passed";
    if (i === idx && job.status !== "done") {
      li.className = "current";
      li.setAttribute("aria-current", "step");
    }
    if (job.status === "done" && i === idx) li.className = "current";
    steps.append(li);
  });

  const isDone = job.status === "done";
  $("doneInfo").hidden = !isDone;
  if (isDone) {
    $("closedAt").textContent = job.closed_at ? t("finished", { when: dateTime.format(new Date(job.closed_at)) }) : "";
    $("checklist").textContent = checklist ? t("checklist", { done: checklist.done, total: checklist.total }) : "";
    $("signature").textContent = signature
      ? t("signed", {
          name: String(signature.signer_name).split(" ")[0],
          when: `${dayOnly.format(new Date(signature.signed_at))}, ${timeOnly.format(new Date(signature.signed_at))}`,
        })
      : "";
  }
  $("updated").textContent = t("updated", { time: timeOnly.format(new Date()) });
  $("loading").hidden = true;
  $("invalid").hidden = true;
  $("view").hidden = false;
}

if (!token || !cfg?.supabaseUrl || !cfg?.supabaseKey) {
  showInvalid("invalid");
} else {
  const client = createClient(cfg.supabaseUrl, cfg.supabaseKey, { auth: { persistSession: false } });
  let shown = false;

  async function refetch() {
    try {
      const { data, error } = await client.rpc("track_job", { token });
      if (error) throw error;
      if (data == null) return showInvalid("invalid");
      render(data);
      shown = true;
    } catch {
      if (!shown) showInvalid("error");
    }
  }

  let timer;
  const refetchSoon = () => {
    clearTimeout(timer);
    timer = setTimeout(refetch, 500);
  };

  refetch();
  client
    .channel("track:" + token)
    .on("broadcast", { event: "changed" }, refetchSoon)
    .subscribe();
  setInterval(refetch, 60000);
  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible") refetchSoon();
  });
  window.addEventListener("online", refetchSoon);
}
