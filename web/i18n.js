// Text for the static pages, in English and Spanish. The language follows the browser.
// Elements with data-i18n="key" are filled in when the page loads; scripts call t("key", {name: value}).
(function () {
  var T = {
    en: {
      tagline: "Jobs app for small trade businesses.",
      source: "Source on GitHub",
      confirmed_ok: "Email confirmed",
      confirmed_ok_message: "Go back to Kod Field and sign in.",
      confirmed_bad: "Link not valid",
      confirmed_bad_message: "This link has expired or was already used. Open Kod Field and sign in; if it says your email isn't confirmed, sign up again for a new link.",
      invalid: "This link isn't valid anymore. Ask the business for a new one.",
      error: "Couldn't load the visit. Check your connection; we'll retry.",
      scheduled: "Scheduled",
      on_the_way: "On the way",
      in_progress: "In progress",
      done: "Done",
      cancelled: "This visit was cancelled.",
      technician: "Technician: {name}",
      finished: "Finished {when}",
      checklist: "Checklist: {done} of {total} done",
      signed: "Signed by {name} on {when}",
      updated: "Updated {time}",
      call: "Call {phone}",
      to: "to"
    },
    es: {
      tagline: "App de trabajos para pequeños negocios de oficios.",
      source: "Código en GitHub",
      confirmed_ok: "Correo confirmado",
      confirmed_ok_message: "Volvé a Kod Field e iniciá sesión.",
      confirmed_bad: "Enlace no válido",
      confirmed_bad_message: "Este enlace venció o ya se usó. Abrí Kod Field e iniciá sesión; si dice que tu correo no está confirmado, registrate de nuevo para recibir un enlace nuevo.",
      invalid: "Este enlace ya no es válido. Pedile uno nuevo a la empresa.",
      error: "No se pudo cargar la visita. Revisá tu conexión; vamos a reintentar.",
      scheduled: "Programado",
      on_the_way: "En camino",
      in_progress: "En curso",
      done: "Terminado",
      cancelled: "Este trabajo se canceló.",
      technician: "Técnico: {name}",
      finished: "Terminado {when}",
      checklist: "Lista de pasos: {done} de {total} hechos",
      signed: "Firmado por {name} el {when}",
      updated: "Actualizado {time}",
      call: "Llamar al {phone}",
      to: "a"
    }
  };
  var lang = (navigator.language || "en").toLowerCase().indexOf("es") === 0 ? "es" : "en";
  document.documentElement.lang = lang;
  window.KOD_LANG = lang;
  window.t = function (key, vars) {
    vars = vars || {};
    return T[lang][key].replace(/\{(\w+)\}/g, function (_, k) {
      return vars[k] == null ? "" : vars[k];
    });
  };
  document.querySelectorAll("[data-i18n]").forEach(function (el) {
    el.textContent = window.t(el.getAttribute("data-i18n"));
  });
})();
