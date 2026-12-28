(function () {
  'use strict';

  var form = document.getElementById('lookup');
  var input = document.getElementById('repo');
  var button = document.getElementById('go');
  var statusBox = document.getElementById('status');
  var result = document.getElementById('result');
  var REPO_PATTERN = /^([A-Za-z0-9](?:[A-Za-z0-9]|-(?=[A-Za-z0-9])){0,38})\/([A-Za-z0-9._-]{1,100})$/;

  function $(id) { return document.getElementById(id); }
  function text(id, value) { $(id).textContent = value; }
  function fmt(n) { return new Intl.NumberFormat('en-US').format(n); }

  function show(message, kind) {
    statusBox.textContent = message;
    statusBox.className = 'status ' + (kind || '');
    statusBox.hidden = false;
  }

  function hideStatus() { statusBox.hidden = true; }

  // Accept "owner/name" or a full github.com URL.
  function parse(value) {
    var cleaned = value.trim().replace(/^https?:\/\/(www\.)?github\.com\//i, '').replace(/\.git$/i, '').replace(/\/+$/, '');
    var match = REPO_PATTERN.exec(cleaned);
    return match ? { owner: match[1], name: match[2] } : null;
  }

  function colourFor(score) {
    if (score >= 75) { return '#3ecf8e'; }
    if (score >= 50) { return '#ffb84d'; }
    return '#ff6b6b';
  }

  var LANG_COLOURS = ['#4f8cff', '#ff9900', '#3ecf8e', '#c084fc', '#ff6b6b', '#2dd4bf', '#facc15', '#94a3b8'];

  function render(data) {
    text('r-name', data.fullName);
    text('r-desc', data.description || 'No description provided.');
    text('r-score', data.healthScore);
    var ring = $('r-ring');
    ring.style.setProperty('--pct', data.healthScore + '%');
    ring.style.setProperty('--col', colourFor(data.healthScore));
    text('r-stars', fmt(data.stars));
    text('r-forks', fmt(data.forks));
    text('r-issues', fmt(data.openIssues));
    text('r-watchers', fmt(data.watchers));

    var activity = $('r-activity');
    activity.textContent = data.activity;
    activity.className = 'pill pill-' + data.activity.toLowerCase();
    text('r-push', data.daysSinceLastPush < 0 ? '' : 'last push ' + data.daysSinceLastPush + ' day(s) ago');
    // GitHub reports NOASSERTION for licences it cannot classify (for example source-available licences).
    text('r-license', !data.license ? 'No licence detected'
      : data.license === 'NOASSERTION' ? 'Custom or non-standard licence' : data.license);
    text('r-created', data.createdAt ? new Date(data.createdAt).toLocaleDateString() : 'unknown');
    var link = $('r-link');
    link.textContent = data.url;
    if (/^https:\/\/github\.com\//.test(data.url)) { link.href = data.url; } else { link.removeAttribute('href'); }

    var topics = $('r-topics');
    topics.replaceChildren();
    (data.topics || []).slice(0, 8).forEach(function (t) {
      var span = document.createElement('span');
      span.className = 'tag';
      span.textContent = t;
      topics.appendChild(span);
    });

    var bar = $('r-bar');
    var legend = $('r-legend');
    bar.replaceChildren();
    legend.replaceChildren();
    (data.languages || []).slice(0, 8).forEach(function (lang, i) {
      var seg = document.createElement('span');
      seg.className = 'seg';
      seg.style.width = Math.max(lang.percent, 1) + '%';
      seg.style.background = LANG_COLOURS[i % LANG_COLOURS.length];
      seg.title = lang.name + ' ' + lang.percent + '%';
      bar.appendChild(seg);

      var li = document.createElement('li');
      var dot = document.createElement('span');
      dot.className = 'dot';
      dot.style.background = LANG_COLOURS[i % LANG_COLOURS.length];
      li.appendChild(dot);
      li.appendChild(document.createTextNode(lang.name + ' ' + lang.percent + '%'));
      legend.appendChild(li);
    });
    if (!(data.languages || []).length) {
      legend.textContent = 'No language data available.';
    }
    result.hidden = false;
  }

  function lookup(value) {
    var repo = parse(value);
    if (!repo) {
      result.hidden = true;
      show('Enter a repository as owner/name, for example kubernetes/kubernetes.', 'error');
      return;
    }
    button.disabled = true;
    show('Checking ' + repo.owner + '/' + repo.name + '...', 'loading');
    fetch('/api/v1/repos/' + encodeURIComponent(repo.owner) + '/' + encodeURIComponent(repo.name), { headers: { 'Accept': 'application/json' } })
      .then(function (response) {
        return response.json().catch(function () { return {}; }).then(function (body) { return { ok: response.ok, status: response.status, body: body, retry: response.headers.get('Retry-After') }; });
      })
      .then(function (r) {
        if (r.ok) {
          hideStatus();
          render(r.body);
          // Keep the address bar shareable: ?q=owner/name reopens this result.
          if (window.history && window.history.replaceState) {
            window.history.replaceState(null, '', '?q=' + encodeURIComponent(repo.owner + '/' + repo.name));
          }
          return;
        }
        result.hidden = true;
        var msg = r.body && r.body.detail ? r.body.detail : 'Something went wrong.';
        if (r.status === 429 && r.retry) { msg += ' Try again in ' + r.retry + ' seconds.'; }
        show(msg, 'error');
      })
      .catch(function () {
        result.hidden = true;
        show('Could not reach the service. Check your connection and try again.', 'error');
      })
      .then(function () { button.disabled = false; });
  }

  form.addEventListener('submit', function (event) {
    event.preventDefault();
    lookup(input.value);
  });

  document.querySelectorAll('.chip').forEach(function (chip) {
    chip.addEventListener('click', function () {
      input.value = chip.getAttribute('data-repo');
      lookup(input.value);
    });
  });

  var initial = new URLSearchParams(window.location.search).get('q');
  if (initial) {
    input.value = initial;
    lookup(initial);
  }

  fetch('/api/v1/info').then(function (r) { return r.ok ? r.json() : null; }).then(function (info) {
    if (!info) { return; }
    text('b-version', info.version);
    text('b-commit', info.commit.length > 12 ? info.commit.substring(0, 12) : info.commit);
    text('b-instance', info.instance);
    $('build').hidden = false;
  }).catch(function () { /* the build panel is optional */ });
})();
