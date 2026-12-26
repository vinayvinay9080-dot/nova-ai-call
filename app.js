/* NOVA AI CALL - Built by Vinay.
   Web UI logic. Native bridge (NovaNative) handles: Gemini key storage,
   Gemini chat/TTS, mic recognition, permissions, call screening role,
   SMS, dialer, reminders and local call/summary storage.
   The API key value never enters this JavaScript. */
(function () {
  "use strict";
  var N = window.NovaNative || null;

  var VOICES = [
    { id: "f_natural", name: "Natural Indian Female", gender: "female", desc: "Warm Karnataka girl voice", langs: ["kannada", "english", "hindi"] },
    { id: "f_friendly", name: "Friendly Female", gender: "female", desc: "Breezy and welcoming", langs: ["kannada", "english", "hindi"] },
    { id: "f_professional", name: "Professional Female", gender: "female", desc: "Firm business voice", langs: ["english", "hindi", "kannada"] },
    { id: "f_soft", name: "Soft Female", gender: "female", desc: "Calm and gentle", langs: ["kannada", "english", "hindi"] },
    { id: "f_energetic", name: "Energetic Female", gender: "female", desc: "Bright and lively", langs: ["english", "kannada", "hindi"] },
    { id: "m_natural", name: "Natural Indian Male", gender: "male", desc: "Warm Karnataka man voice", langs: ["kannada", "english", "hindi"] },
    { id: "m_friendly", name: "Friendly Male", gender: "male", desc: "Relaxed and welcoming", langs: ["kannada", "english", "hindi"] },
    { id: "m_professional", name: "Professional Male", gender: "male", desc: "Firm business voice", langs: ["english", "hindi", "kannada"] },
    { id: "m_calm", name: "Calm Male", gender: "male", desc: "Steady and reassuring", langs: ["kannada", "english", "hindi"] },
    { id: "m_energetic", name: "Energetic Male", gender: "male", desc: "Upbeat and cheerful", langs: ["english", "kannada", "hindi"] }
  ];

  var LANG_NAMES = { auto: "Auto", kn: "Kannada", en: "English", kanglish: "Kanglish",
    hi: "Hindi", te: "Telugu", ta: "Tamil", ml: "Malayalam" };
  var LANG_CODES = { Kannada: "kn-IN", Kanglish: "kn-IN", English: "en-IN",
    Hindi: "hi-IN", Telugu: "te-IN", Tamil: "ta-IN", Malayalam: "ml-IN" };

  var state = { settings: {}, permissions: {}, calls: [], summaries: [],
    reminders: [], screeningRoleHeld: false };
  var voiceFilter = "all";
  var session = { active: false, startedAt: 0, timer: null, transcript: [],
    caller: "", type: "Unknown caller", language: "English", busy: false };
  var geminiWaiter = null;
  var toastTimer = null;

  function $(id) { return document.getElementById(id); }
  function esc(s) {
    return String(s == null ? "" : s).replace(/[&<>"']/g, function (c) {
      return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c];
    });
  }
  function toast(msg) {
    var t = $("toast");
    t.textContent = msg;
    t.classList.add("show");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { t.classList.remove("show"); }, 4200);
  }
  function fmtTime(ts) {
    if (!ts) return "";
    var d = new Date(ts);
    return d.toLocaleDateString() + " " +
      d.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
  }
  function voiceById(id) {
    for (var i = 0; i < VOICES.length; i++) if (VOICES[i].id === id) return VOICES[i];
    return VOICES[0];
  }
  function detectLanguage(text) {
    if (!text) return "English";
    for (var i = 0; i < text.length; i++) {
      var c = text.charCodeAt(i);
      if (c >= 0x0C80 && c <= 0x0CFF) return "Kannada";
      if (c >= 0x0900 && c <= 0x097F) return "Hindi";
      if (c >= 0x0C00 && c <= 0x0C7F) return "Telugu";
      if (c >= 0x0B80 && c <= 0x0BFF) return "Tamil";
      if (c >= 0x0D00 && c <= 0x0D7F) return "Malayalam";
    }
    var lower = text.toLowerCase();
    var words = ["iddira", "iddare", "beku", "heli", "helabahuda", "sari",
      "namaskara", "mane", "alli", "iga", "nimge", "enu", "swalpa", "maadi",
      "barthini", "hogi", "illa", "howdu"];
    var hits = 0;
    words.forEach(function (w) {
      if (new RegExp("\\b" + w + "\\b").test(lower)) hits++;
    });
    if (hits >= 2 || (hits === 1 && lower.length < 60)) return "Kanglish";
    return "English";
  }

  /* ---------------------------------------------------------- state */
  function loadState() {
    if (N && N.getState) {
      try { state = JSON.parse(N.getState()); } catch (e) { /* keep old */ }
    } else {
      var saved = {};
      try { saved = JSON.parse(localStorage.getItem("nova_settings") || "{}"); }
      catch (e) { saved = {}; }
      state = { settings: Object.assign({
          assistantOn: true, silenceSpam: true, handleOnReject: true,
          rejectScope: "any", autoMessageOnReject: false, ownerName: "Vinay",
          messageTemplate: "", deliveryInstructions: "", personality: "Friendly",
          customInstructions: "", language: "auto", voiceId: "f_natural",
          voiceSpeed: 1, theme: "dark", model: "gemini-flash-latest", hasKey: false
        }, saved),
        permissions: {}, calls: [], summaries: [], reminders: [],
        screeningRoleHeld: false };
    }
    if (!state.settings) state.settings = {};
    renderAll();
  }

  function saveSettings(patch) {
    Object.assign(state.settings, patch);
    if (N && N.saveSettings) N.saveSettings(JSON.stringify(patch));
    else localStorage.setItem("nova_settings", JSON.stringify(state.settings));
  }

  function renderAll() {
    var s = state.settings;
    document.documentElement.setAttribute("data-theme", s.theme || "dark");
    $("assistantOn").checked = s.assistantOn !== false;
    $("heroStatus").textContent = s.assistantOn === false
      ? "Assistant is OFF. Calls ring normally."
      : state.screeningRoleHeld
        ? "Assistant ON • call screening active • unknown + on-reject help"
        : "Assistant ON • finish setup below for call screening";
    $("chipVoice").textContent = "Voice: " + voiceById(s.voiceId).name;
    $("chipLang").textContent = "Language: " + (LANG_NAMES[s.language] || "Auto");
    var chipKey = $("chipKey");
    chipKey.textContent = s.hasKey ? "Gemini key: saved ✓" : "Gemini key: not saved";
    chipKey.className = "chip " + (s.hasKey ? "ok" : "warn");
    renderSetup();
    renderCalls($("recentCalls"), (state.calls || []).slice(0, 5));
    renderCalls($("callList"), state.calls || []);
    renderVoices();
    renderHistory();
    renderReminders();
    renderSettingsForm();
  }

  function setupRow(done, title, desc, btnLabel, action) {
    return '<div class="setup-item"><div><div>' +
      (done ? '<span class="done">✓</span> ' : "○ ") + esc(title) +
      '</div><div class="muted small">' + esc(desc) + "</div></div>" +
      (done ? "" : '<button class="btn small" data-setup="' + action + '">' +
        esc(btnLabel) + "</button>") + "</div>";
  }

  function renderSetup() {
    var s = state.settings, p = state.permissions || {};
    var html = "";
    html += setupRow(!!s.hasKey, "Gemini key",
      "For AI conversation + natural voices. Stored only on this phone.",
      "Add key", "key");
    html += setupRow(!!state.screeningRoleHeld, "Call screening app",
      "Lets NOVA identify unknown callers and silence suspected spam.",
      "Enable", "role");
    html += setupRow(!!p.contacts, "Contacts permission",
      "Tell saved contacts apart from unknown callers.", "Allow", "contacts");
    html += setupRow(!!p.phoneState, "Phone permission",
      "Notice when you reject or miss a call.", "Allow", "phoneState");
    html += setupRow(!!p.callLog, "Call log permission",
      "Read caller number + rejected/missed status.", "Allow", "callLog");
    html += setupRow(!!p.notifications, "Notifications",
      "Call alerts, summaries and reminders.", "Allow", "notifications");
    html += setupRow(!!p.sms, "SMS permission (optional)",
      "Only for sending the AI message. Auto-send stays OFF until you enable it.",
      "Allow", "sms");
    html += setupRow(!!p.microphone, "Microphone (optional)",
      "For the in-app AI conversation session.", "Allow", "microphone");
    $("setupList").innerHTML = html;
    Array.prototype.forEach.call(
      document.querySelectorAll("[data-setup]"), function (btn) {
        btn.onclick = function () {
          var a = btn.getAttribute("data-setup");
          if (a === "key") { showTab("settings"); $("apiKey").focus(); }
          else if (a === "role") { if (N) N.requestScreeningRole(); }
          else if (N) N.requestPermission(a);
          else toast("Permissions work inside the Android app.");
        };
      });
  }

  function callItemHtml(c) {
    var who = c.name ? c.name : (c.number || "Withheld number");
    var tags = "";
    if (c.known) tags += '<span class="tag known">known</span>';
    else tags += '<span class="tag">unknown</span>';
    if (c.category) tags += '<span class="tag' +
      (c.suspectedSpam ? " spam" : c.urgent ? " urgent" : "") + '">' +
      esc(c.category) + (c.suspectedSpam ? " (suspected)" : "") + "</span>";
    var actions = "";
    if (c.number && String(c.number).replace(/[^0-9]/g, "").length >= 7) {
      actions = '<div class="call-actions">' +
        '<button class="btn small" data-call="' + esc(c.number) + '">Call back</button>' +
        '<button class="btn small" data-sms="' + esc(c.number) + '">Send AI message</button></div>';
    }
    return '<div class="call-item"><div><div><b>' + esc(who) + "</b>" + tags +
      '</div><div class="muted small">' + esc(c.number || "") + " • " +
      esc(c.status || "") + " • " + fmtTime(c.time) + "</div>" +
      (c.reason ? '<div class="muted small">' + esc(c.reason) + "</div>" : "") +
      actions + "</div></div>";
  }

  function renderCalls(el, calls) {
    if (!el) return;
    el.innerHTML = calls.length ? calls.map(callItemHtml).join("")
      : '<p class="muted">No calls yet. Screened and rejected calls appear here.</p>';
    Array.prototype.forEach.call(el.querySelectorAll("[data-call]"), function (b) {
      b.onclick = function () { if (N) N.openDialer(b.getAttribute("data-call")); };
    });
    Array.prototype.forEach.call(el.querySelectorAll("[data-sms]"), function (b) {
      b.onclick = function () {
        if (N) N.sendAiMessage(b.getAttribute("data-sms"));
        else toast("SMS works inside the Android app.");
      };
    });
  }

  /* ---------------------------------------------------------- voices */
  function renderVoices() {
    var s = state.settings;
    $("voiceSpeed").value = s.voiceSpeed || 1;
    $("speedVal").textContent = Number(s.voiceSpeed || 1).toFixed(2).replace(/0$/, "") + "×";
    var list = VOICES.filter(function (v) {
      if (voiceFilter === "all") return true;
      if (voiceFilter === "female" || voiceFilter === "male")
        return v.gender === voiceFilter;
      return v.langs.indexOf(voiceFilter) >= 0;
    });
    $("voiceGrid").innerHTML = list.map(function (v) {
      var selected = s.voiceId === v.id;
      return '<div class="voice-card' + (selected ? " selected" : "") + '">' +
        '<div class="voice-avatar">' + (v.gender === "female" ? "♀" : "♂") + "</div>" +
        '<div class="voice-name">' + esc(v.name) +
        (selected ? ' <span class="tag known">selected</span>' : "") + "</div>" +
        '<div class="muted small">' + esc(v.desc) + "</div>" +
        '<div class="muted small">Kannada • English • Hindi • Kanglish</div>' +
        '<div class="call-actions">' +
        '<button class="btn small" data-preview="' + v.id + '">▶ Preview</button>' +
        '<button class="btn small" data-select="' + v.id + '">' +
        (selected ? "Selected" : "Use this voice") + "</button></div></div>";
    }).join("");
    Array.prototype.forEach.call(
      document.querySelectorAll("[data-preview]"), function (b) {
        b.onclick = function () { previewVoice(b.getAttribute("data-preview")); };
      });
    Array.prototype.forEach.call(
      document.querySelectorAll("[data-select]"), function (b) {
        b.onclick = function () {
          saveSettings({ voiceId: b.getAttribute("data-select") });
          toast("Voice changed: " + voiceById(b.getAttribute("data-select")).name);
          renderAll();
        };
      });
  }

  function previewText() {
    var lang = state.settings.language;
    if (lang === "kn") return "Namaskara! Naanu NOVA AI assistant. Phone owner iga busy iddare. Nimge enu help beku?";
    if (lang === "hi") return "Namaste! Main NOVA AI assistant hoon. Phone owner abhi busy hain. Aapko kya madad chahiye?";
    if (lang === "kanglish") return "Namaskara! Naanu NOVA AI assistant. Owner iga busy iddare, nimge enu help beku?";
    return "Hello! I'm NOVA, an AI assistant helping with this call on behalf of the phone owner. How can I help you?";
  }

  function speak(text, voiceId, langName) {
    var s = state.settings;
    var code = LANG_CODES[langName] ||
      (s.language === "kn" || s.language === "kanglish" ? "kn-IN" : "en-IN");
    if (N && N.speak) {
      N.speak(text, voiceId || s.voiceId || "f_natural",
        Number(s.voiceSpeed || 1), code);
    } else if (window.speechSynthesis) {
      var u = new SpeechSynthesisUtterance(text);
      u.lang = code;
      u.rate = Number(s.voiceSpeed || 1);
      speechSynthesis.cancel();
      speechSynthesis.speak(u);
      toast("Browser phone-voice fallback preview.");
    }
  }

  function previewVoice(id) {
    speak(previewText(), id,
      state.settings.language === "hi" ? "Hindi" : "Kannada");
  }

  /* --------------------------------------------------------- history */
  function renderHistory() {
    var q = ($("historySearch").value || "").toLowerCase();
    var list = (state.summaries || []).filter(function (x) {
      if (!q) return true;
      return JSON.stringify(x).toLowerCase().indexOf(q) >= 0;
    });
    $("historyList").innerHTML = list.length ? list.map(function (x) {
      return '<div class="card"><div class="row-between"><b>' +
        esc(x.caller || "Caller") + '</b><span class="muted small">' +
        fmtTime(x.time) + "</span></div>" +
        '<div class="muted small">' + esc(x.type || "") + " • " +
        esc(x.language || "") + " • " + esc(x.status || "") + "</div>" +
        '<div class="summary">' + esc(x.text || x.summary || "") + "</div>" +
        '<div class="call-actions"><button class="btn small danger" ' +
        'data-del-summary="' + x.id + '">Delete</button></div></div>';
    }).join("") : '<div class="card"><p class="muted">No summaries yet. ' +
      "Finish an AI session in Calls to create one.</p></div>";
    Array.prototype.forEach.call(
      document.querySelectorAll("[data-del-summary]"), function (b) {
        b.onclick = function () {
          if (N) N.deleteSummary(b.getAttribute("data-del-summary"));
          else {
            state.summaries = state.summaries.filter(function (x) {
              return String(x.id) !== b.getAttribute("data-del-summary");
            });
            renderHistory();
          }
        };
      });
  }

  function renderReminders() {
    var list = state.reminders || [];
    $("reminderList").innerHTML = list.length
      ? "<h3>Callback reminders</h3>" + list.map(function (r) {
          return '<div class="reminder-item"><div>' + esc(r.title) +
            (r.number ? " • " + esc(r.number) : "") +
            '<div class="muted small">' + fmtTime(r.time) + "</div></div>" +
            '<button class="btn small danger" data-del-reminder="' + r.id +
            '">Delete</button></div>';
        }).join("")
      : "";
    Array.prototype.forEach.call(
      document.querySelectorAll("[data-del-reminder]"), function (b) {
        b.onclick = function () {
          if (N) N.deleteReminder(b.getAttribute("data-del-reminder"));
        };
      });
  }

  /* -------------------------------------------------------- settings */
  function renderSettingsForm() {
    var s = state.settings;
    $("keyStatus").textContent = s.hasKey
      ? "Key: saved on this phone ✓ (value hidden)"
      : "Key: not saved";
    if (document.activeElement !== $("model")) $("model").value = s.model || "gemini-flash-latest";
    $("ownerName").value = s.ownerName || "Vinay";
    $("personality").value = s.personality || "Friendly";
    $("language").value = s.language || "auto";
    if (document.activeElement !== $("customInstructions"))
      $("customInstructions").value = s.customInstructions || "";
    if (document.activeElement !== $("deliveryInstructions"))
      $("deliveryInstructions").value = s.deliveryInstructions || "";
    $("silenceSpam").checked = s.silenceSpam !== false;
    $("handleOnReject").checked = s.handleOnReject !== false;
    $("rejectScope").value = s.rejectScope || "any";
    $("autoMessage").checked = !!s.autoMessageOnReject;
    if (document.activeElement !== $("messageTemplate"))
      $("messageTemplate").value = s.messageTemplate || "";
  }

  function bindSettings() {
    $("assistantOn").onchange = function () {
      saveSettings({ assistantOn: this.checked });
      toast(this.checked ? "Assistant ON" : "Assistant OFF");
      renderAll();
    };
    $("themeBtn").onclick = function () {
      var next = state.settings.theme === "light" ? "dark" : "light";
      saveSettings({ theme: next });
      document.documentElement.setAttribute("data-theme", next);
    };
    $("saveKeyBtn").onclick = function () {
      var key = $("apiKey").value.trim();
      if (!key) { toast("Paste your Gemini key first."); return; }
      if (N) N.saveKey(key);
      $("apiKey").value = "";
      if (!N) toast("Key saving works inside the Android app.");
    };
    $("testKeyBtn").onclick = function () {
      if (N) N.testKey(); else toast("Key test works inside the Android app.");
    };
    $("clearKeyBtn").onclick = function () { if (N) N.clearKey(); };
    $("model").onchange = function () {
      saveSettings({ model: this.value.trim() || "gemini-flash-latest" });
      toast("Model saved.");
    };
    $("ownerName").onchange = function () { saveSettings({ ownerName: this.value.trim() }); };
    $("personality").onchange = function () { saveSettings({ personality: this.value }); };
    $("language").onchange = function () {
      saveSettings({ language: this.value }); renderAll();
    };
    $("customInstructions").onchange = function () {
      saveSettings({ customInstructions: this.value });
    };
    $("deliveryInstructions").onchange = function () {
      saveSettings({ deliveryInstructions: this.value });
    };
    $("silenceSpam").onchange = function () { saveSettings({ silenceSpam: this.checked }); };
    $("handleOnReject").onchange = function () { saveSettings({ handleOnReject: this.checked }); };
    $("rejectScope").onchange = function () { saveSettings({ rejectScope: this.value }); };
    $("autoMessage").onchange = function () {
      saveSettings({ autoMessageOnReject: this.checked });
      toast(this.checked
        ? "Auto AI message ON. It needs SMS permission to send."
        : "Auto AI message OFF. NOVA will only notify you.");
    };
    $("messageTemplate").onchange = function () {
      saveSettings({ messageTemplate: this.value });
      toast("AI message template saved.");
    };
    $("appSettingsBtn").onclick = function () { if (N) N.openAppSettings(); };
    $("deleteAllBtn").onclick = function () {
      if (confirm("Delete ALL NOVA data on this phone, including saved key, calls and summaries?")) {
        if (N) N.deleteAllData();
        else { localStorage.removeItem("nova_settings"); loadState(); }
      }
    };
    $("clearCallsBtn").onclick = function () { if (N) N.clearCalls(); };
    $("historySearch").oninput = renderHistory;
    $("voiceSpeed").oninput = function () {
      $("speedVal").textContent = Number(this.value).toFixed(2).replace(/0$/, "") + "×";
    };
    $("voiceSpeed").onchange = function () {
      saveSettings({ voiceSpeed: Number(this.value) });
    };
    Array.prototype.forEach.call(document.querySelectorAll(".filter"), function (b) {
      b.onclick = function () {
        voiceFilter = b.getAttribute("data-filter");
        Array.prototype.forEach.call(document.querySelectorAll(".filter"),
          function (x) { x.classList.toggle("active", x === b); });
        renderVoices();
      };
    });
  }

  /* ---------------------------------------------------------- gemini */
  function askGemini(payload) {
    return new Promise(function (resolve, reject) {
      if (!N || !N.askGemini) { reject(new Error("no-native")); return; }
      if (!state.settings.hasKey) { reject(new Error("no-key")); return; }
      geminiWaiter = { resolve: resolve, reject: reject };
      N.askGemini(JSON.stringify(payload));
      setTimeout(function () {
        if (geminiWaiter) { geminiWaiter = null; reject(new Error("timeout")); }
      }, 60000);
    });
  }

  function geminiText(body) {
    try {
      var root = JSON.parse(body);
      var parts = root.candidates[0].content.parts;
      return parts.map(function (p) { return p.text || ""; }).join("").trim();
    } catch (e) { return ""; }
  }

  function systemPrompt() {
    var s = state.settings;
    return "You are NOVA AI CALL, an AI phone call assistant built by Vinay. " +
      "You are helping on behalf of the phone owner (" + (s.ownerName || "Vinay") +
      "), who is busy. ALWAYS be honest that you are an AI assistant; never " +
      "pretend to be the owner or any person. Detect the caller's language " +
      "(Kannada, English, Kanglish, Hindi, Telugu, Tamil, Malayalam) and " +
      "reply in the same language, short and natural, one question at a time. " +
      "Personality: " + (s.personality || "Friendly") + ". " +
      "Call type: " + session.type + ". " +
      "For delivery: ask what delivery, share ONLY these owner-approved " +
      "instructions if relevant: \"" + (s.deliveryInstructions || "(none given)") +
      "\". For appointments/service: record details and timings, but never " +
      "confirm bookings, payments or commitments - say the owner will confirm. " +
      "For unknown callers: ask name, reason, urgency; take a message. " +
      "For suspected spam: politely end, flag suspicious requests. " +
      "NEVER share OTP, passwords, banking details, address or personal data. " +
      "If urgent/emergency: ask what happened and callback number, say the " +
      "owner will be informed immediately. " +
      (s.customInstructions ? "Owner instructions: " + s.customInstructions : "");
  }

  function offlineReply(callerText) {
    var lang = detectLanguage(callerText);
    if (lang === "Kannada" || lang === "Kanglish") {
      return "Namaskara! Naanu AI assistant. Phone owner iga busy iddare. " +
        "Nimma hesaru, call maadida reason, mattu urgent aa anta helabahuda? " +
        "Naanu avarige message kaluhisuttini.";
    }
    if (lang === "Hindi") {
      return "Namaste! Main AI assistant hoon. Phone owner abhi busy hain. " +
        "Kripya apna naam, call ka karan aur kya yah urgent hai, batayein. " +
        "Main unhe message bhej dungi.";
    }
    return "Hello! I'm an AI assistant helping on behalf of the phone owner, " +
      "who is busy right now. Please tell me your name, reason for calling, " +
      "and whether it is urgent. I will pass your message to them.";
  }

  /* --------------------------------------------------------- session */
  function addBubble(role, text, lang) {
    session.transcript.push({ role: role, text: text, lang: lang || "",
      time: Date.now() });
    var div = document.createElement("div");
    div.className = "bubble " + role;
    div.innerHTML = '<span class="meta">' +
      (role === "ai" ? "NOVA AI assistant" : "Caller") +
      (lang ? " • " + esc(lang) : "") + "</span>" + esc(text);
    $("transcript").appendChild(div);
    div.scrollIntoView({ behavior: "smooth", block: "nearest" });
  }

  function introText() {
    var s = state.settings;
    if (s.language === "kn" || s.language === "kanglish") {
      return "Namaskara! Naanu AI assistant. Phone owner iga busy iddare. Nimge enu help beku?";
    }
    if (s.language === "hi") {
      return "Namaste! Main AI assistant hoon. Phone owner abhi busy hain. Aapko kya madad chahiye?";
    }
    return "Hello! I'm an AI assistant helping with this call on behalf of " +
      "the phone owner, who is busy right now. How can I help you?";
  }

  function startSession() {
    session.active = true;
    session.startedAt = Date.now();
    session.transcript = [];
    session.caller = $("callerInfo").value.trim() || "Unknown caller";
    session.type = $("callType").value;
    session.language = LANG_NAMES[state.settings.language] || "English";
    if (session.language === "Auto") session.language = "Kannada";
    $("transcript").innerHTML = "";
    $("summaryBox").innerHTML = "";
    $("startSessionBtn").disabled = true;
    $("micBtn").disabled = false;
    $("endSessionBtn").disabled = false;
    $("sessionStatus").textContent =
      "Live AI session (in-app, not a cellular call) • " + session.type +
      " • caller: " + session.caller;
    clearInterval(session.timer);
    session.timer = setInterval(function () {
      var sec = Math.floor((Date.now() - session.startedAt) / 1000);
      $("sessionTimer").textContent =
        String(Math.floor(sec / 60)).padStart(2, "0") + ":" +
        String(sec % 60).padStart(2, "0");
    }, 500);
    var intro = introText();
    addBubble("ai", intro, session.language);
    speak(intro, null, session.language);
  }

  function callerSays(text) {
    text = (text || "").trim();
    if (!text) return;
    if (!session.active) startSession();
    if (session.busy) { toast("NOVA is replying, one second…"); return; }
    var lang = detectLanguage(text);
    session.language = lang;
    addBubble("caller", text, lang);
    session.busy = true;
    $("sessionStatus").textContent = "NOVA is thinking… (" + lang + ")";
    $("wave").classList.add("active");

    var contents = session.transcript.map(function (m) {
      return { role: m.role === "ai" ? "model" : "user",
        parts: [{ text: m.text }] };
    });
    var payload = {
      systemInstruction: { parts: [{ text: systemPrompt() }] },
      contents: contents,
      generationConfig: { temperature: 0.7, maxOutputTokens: 300 }
    };
    askGemini(payload).then(function (body) {
      var reply = geminiText(body);
      if (!reply) throw new Error("empty");
      finishReply(reply, lang);
    }).catch(function (err) {
      if (err.message === "no-key") {
        toast("Offline fallback reply: add Gemini key for smart conversation.");
      } else {
        toast("AI unavailable right now. Offline fallback reply used.");
      }
      finishReply(offlineReply(text), lang);
    });
  }

  function finishReply(reply, lang) {
    session.busy = false;
    addBubble("ai", reply, lang);
    $("sessionStatus").textContent =
      "Live AI session • language: " + lang + " • tap mic for caller";
    speak(reply, null, lang);
  }

  function localSummary() {
    var callerLines = session.transcript.filter(function (m) {
      return m.role === "caller";
    }).map(function (m) { return m.text; });
    var aiLines = session.transcript.filter(function (m) {
      return m.role === "ai";
    }).map(function (m) { return m.text; });
    var urgent = /urgent|emergency|hospital|accident/i.test(callerLines.join(" "));
    return {
      caller: session.caller, type: session.type, language: session.language,
      status: "Completed",
      summary: callerLines.length
        ? "Caller said: " + callerLines.join(" | ")
        : "No caller message recorded.",
      aiResponse: aiLines.length ? aiLines[aiLines.length - 1] : "-",
      result: "Message taken by AI assistant.",
      pending: urgent ? "Urgent: contact caller back immediately."
        : "Review message and call back if needed.",
      needsResponse: true
    };
  }

  function endSession() {
    if (!session.active) return;
    session.active = false;
    clearInterval(session.timer);
    $("startSessionBtn").disabled = false;
    $("micBtn").disabled = true;
    $("endSessionBtn").disabled = true;
    if (N && N.stopSpeaking) N.stopSpeaking();
    $("wave").classList.remove("active");
    $("sessionStatus").textContent = "Making call summary…";

    var transcriptText = session.transcript.map(function (m) {
      return (m.role === "ai" ? "AI: " : "Caller: ") + m.text;
    }).join("\n");
    var payload = {
      contents: [{ role: "user", parts: [{ text:
        "Make a structured call summary as JSON only with keys: caller, type, " +
        "language, status, summary, aiResponse, result, pending, needsResponse " +
        "(boolean). Caller: " + session.caller + ". Type: " + session.type +
        ". Transcript:\n" + transcriptText }] }],
      generationConfig: { temperature: 0.2, maxOutputTokens: 500 }
    };
    askGemini(payload).then(function (body) {
      var text = geminiText(body).replace(/```json|```/g, "").trim();
      var parsed = JSON.parse(text);
      saveSummary(parsed);
    }).catch(function () {
      saveSummary(localSummary());
    });
  }

  function saveSummary(x) {
    var entry = {
      id: Date.now(), time: Date.now(),
      caller: x.caller || session.caller, type: x.type || session.type,
      language: x.language || session.language, status: x.status || "Completed",
      summary: x.summary || "-", aiResponse: x.aiResponse || "-",
      result: x.result || "-", pending: x.pending || "",
      needsResponse: !!x.needsResponse,
      transcript: session.transcript
    };
    entry.text = "CALL SUMMARY\nCaller: " + entry.caller +
      "\nCall type: " + entry.type + "\nLanguage: " + entry.language +
      "\nStatus: " + entry.status + "\n\nSummary:\n" + entry.summary +
      "\n\nAI response:\n" + entry.aiResponse + "\n\nResult:\n" + entry.result +
      (entry.pending ? "\n\nPending:\n" + entry.pending : "") +
      "\n\nNeeds your response: " + (entry.needsResponse ? "Yes" : "No");
    $("summaryBox").innerHTML = '<div class="summary">' + esc(entry.text) + "</div>";
    $("sessionStatus").textContent = "Session ended. Summary saved to History.";
    if (N && N.saveSummary) N.saveSummary(JSON.stringify(entry));
    else {
      state.summaries = [entry].concat(state.summaries || []);
      renderHistory();
      toast("Summary saved (browser preview).");
    }
  }

  /* -------------------------------------------------------- outgoing */
  function bindCalls() {
    $("startSessionBtn").onclick = startSession;
    $("endSessionBtn").onclick = endSession;
    $("micBtn").onclick = function () {
      if (N && N.startListening) {
        var lang = state.settings.language || "auto";
        N.startListening(lang === "kanglish" ? "kn" : lang);
      } else toast("Mic works inside the Android app. Type caller words instead.");
    };
    $("sendCallerBtn").onclick = function () {
      callerSays($("callerText").value);
      $("callerText").value = "";
    };
    $("callerText").addEventListener("keydown", function (e) {
      if (e.key === "Enter") $("sendCallerBtn").click();
    });

    $("scriptBtn").onclick = function () {
      var purpose = $("outPurpose").value;
      var details = $("outDetails").value.trim();
      var fallback = "Hello! I'm an AI assistant calling on behalf of " +
        (state.settings.ownerName || "the phone owner") + " regarding " +
        purpose.toLowerCase() + ". " +
        (details ? details + ". " : "") +
        "Could you please help with this? I will not agree to any payment " +
        "or booking without the owner's confirmation. Thank you!";
      $("scriptBox").innerHTML = '<div class="script">Writing script…</div>';
      var payload = {
        contents: [{ role: "user", parts: [{ text:
          "Write a short polite phone call script (max 90 words) for an AI " +
          "assistant honestly introducing itself, calling on behalf of " +
          (state.settings.ownerName || "Vinay") + ". Purpose: " + purpose +
          ". Details: " + (details || "-") +
          ". Include: greeting, purpose, 2 questions, no payment/booking " +
          "commitment without owner confirmation, thank you. Kannada-English " +
          "friendly tone if suitable, else English." }] }],
        generationConfig: { temperature: 0.6, maxOutputTokens: 300 }
      };
      askGemini(payload).then(function (body) {
        var text = geminiText(body);
        $("scriptBox").innerHTML = '<div class="script">' +
          esc(text || fallback) + "</div>";
      }).catch(function () {
        $("scriptBox").innerHTML = '<div class="script">' + esc(fallback) +
          "</div><p class='muted small'>Template script (add Gemini key for AI script).</p>";
      });
    };
    $("outConfirm").onchange = function () {
      $("dialBtn").disabled = !this.checked;
    };
    $("dialBtn").onclick = function () {
      var number = $("outNumber").value.trim();
      if (!number) { toast("Enter the number first."); return; }
      if (!$("outConfirm").checked) { toast("Confirm the call first."); return; }
      if (N) N.openDialer(number);
      else toast("Dialer opens inside the Android app.");
    };
    $("reminderBtn").onclick = function () {
      var title = "Callback: " + $("outPurpose").value +
        ($("outDetails").value.trim() ? " - " + $("outDetails").value.trim() : "");
      if (N) N.addReminder(title, $("outNumber").value.trim(),
        Number($("reminderMins").value));
      else toast("Reminders work inside the Android app.");
    };
  }

  /* ------------------------------------------------------------ tabs */
  function showTab(name) {
    Array.prototype.forEach.call(document.querySelectorAll(".tab"), function (t) {
      t.classList.toggle("active", t.id === "tab-" + name);
    });
    Array.prototype.forEach.call(
      document.querySelectorAll(".bottomnav button"), function (b) {
        b.classList.toggle("active", b.getAttribute("data-tab") === name);
      });
    window.scrollTo(0, 0);
  }

  /* --------------------------------------------------- native events */
  window.__nova = {
    refresh: loadState,
    showTab: showTab,
    onBack: function () { return false; },
    onEvent: function (json) {
      try {
        var e = JSON.parse(json);
        if (e.message) toast(e.message);
      } catch (err) { /* ignore */ }
    },
    onGeminiResult: function (ok, body, code) {
      if (!geminiWaiter) return;
      var w = geminiWaiter;
      geminiWaiter = null;
      if (ok) w.resolve(body);
      else w.reject(new Error(body || ("code " + code)));
    },
    onSpeakingState: function (speaking) {
      $("wave").classList.toggle("active", !!speaking);
    },
    onListeningState: function (listening) {
      $("wave").classList.toggle("active", !!listening);
      $("micBtn").textContent = listening ? "🎙 Listening…" : "🎙 Caller speaks";
      if (listening) $("sessionStatus").textContent = "Listening to caller…";
    },
    onSpeechLevel: function () { },
    onSpeechPartial: function (text) {
      $("sessionStatus").textContent = "Hearing: " + text;
    },
    onSpeechFinal: function (text) { callerSays(text); },
    onSpeechError: function (code, message) { toast(message); }
  };

  Array.prototype.forEach.call(
    document.querySelectorAll(".bottomnav button"), function (b) {
      b.onclick = function () { showTab(b.getAttribute("data-tab")); };
    });

  bindSettings();
  bindCalls();
  loadState();
})();
