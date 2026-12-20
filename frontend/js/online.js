'use strict';
/*
 * NEON ESCAPE - online integration (accounts, scores, leaderboard).
 *
 * This file is deliberately separate from the game code in index.html.
 * The game itself is unchanged: it only dispatches a "neon:game-ended"
 * event when a sector is cleared or a run ends, and this file listens
 * for it and submits the score to the Spring Boot backend.
 *
 * Security notes:
 *  - The JWT lives in an HttpOnly cookie set by the backend. This code
 *    never sees, stores or sends the token manually, and passwords are
 *    only sent once over the login/register request - never stored.
 *  - State-changing requests echo the backend's XSRF-TOKEN cookie in
 *    the X-XSRF-TOKEN header (CSRF double-submit protection).
 *  - If the backend is unreachable the game stays fully playable with
 *    its original LocalStorage save; the player just gets a clear
 *    "online score submission failed" notice.
 */
(function () {
  var API_BASE = (window.NEON_ESCAPE_CONFIG && window.NEON_ESCAPE_CONFIG.apiBaseUrl) || '';

  var state = {
    player: null,          // {id, username, email, createdAt} when logged in
    backendReachable: null, // null = unknown yet, true/false after first call
    leaderboardPage: 0,
    leaderboardTotalPages: 0
  };

  /* ---------------------------------------------------------------
   * Small helpers
   * ------------------------------------------------------------- */
  function el(tag, className, text) {
    var node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined) node.textContent = text;
    return node;
  }

  function escapeHtml(value) {
    return String(value).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }

  function readCookie(name) {
    var match = document.cookie.match(new RegExp('(?:^|; )' + name + '=([^;]*)'));
    return match ? decodeURIComponent(match[1]) : null;
  }

  /* ---------------------------------------------------------------
   * API client
   * ------------------------------------------------------------- */
  // The backend sets an XSRF-TOKEN cookie on any response; make sure we
  // have one before the first POST (e.g. straight to the login form).
  function ensureCsrfCookie() {
    if (readCookie('XSRF-TOKEN')) return Promise.resolve();
    return fetch(API_BASE + '/api/auth/me', { credentials: 'include' })
      .catch(function () { /* offline: the real request will report it */ });
  }

  function api(path, options) {
    options = options || {};
    var method = options.method || 'GET';
    var headers = {};
    if (options.body !== undefined) headers['Content-Type'] = 'application/json';
    if (method !== 'GET') {
      var csrf = readCookie('XSRF-TOKEN');
      if (csrf) headers['X-XSRF-TOKEN'] = csrf;
    }
    return fetch(API_BASE + path, {
      method: method,
      credentials: 'include', // send/receive the HttpOnly auth cookie
      headers: headers,
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined
    }).then(function (response) {
      state.backendReachable = true;
      if (response.status === 204) return null;
      return response.json().catch(function () { return null; }).then(function (data) {
        if (!response.ok && !data) {
          // Non-JSON error (e.g. a static file server's 404 page when the
          // backend is down): treat it as "backend unavailable".
          state.backendReachable = false;
          var unavailable = new Error('Could not reach the game server. Check that the backend is running.');
          unavailable.status = 0;
          throw unavailable;
        }
        if (!response.ok) {
          var error = new Error((data && data.message) || ('Request failed (' + response.status + ')'));
          error.status = response.status;
          error.fieldErrors = (data && data.fieldErrors) || {};
          throw error;
        }
        return data;
      });
    }, function (networkError) {
      state.backendReachable = false;
      var error = new Error('Could not reach the game server. Check that the backend is running.');
      error.status = 0;
      error.cause = networkError;
      throw error;
    });
  }

  function apiPost(path, body) {
    return ensureCsrfCookie().then(function () {
      return api(path, { method: 'POST', body: body });
    });
  }

  /* ---------------------------------------------------------------
   * Toast (score submission results, offline notices, ...)
   * ------------------------------------------------------------- */
  var toast = el('div', 'online-toast');
  toast.setAttribute('role', 'status');
  document.body.appendChild(toast);
  var toastTimer = null;
  function showToast(message, isWarning) {
    toast.textContent = message;
    toast.classList.toggle('warn', !!isWarning);
    toast.classList.add('on');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { toast.classList.remove('on'); }, 5200);
  }

  /* ---------------------------------------------------------------
   * Menu integration: account + leaderboard buttons, status line.
   * The original menu markup is left untouched; we only append.
   * ------------------------------------------------------------- */
  var menuButtons = document.querySelector('#scr-menu .menu-btns');
  var accountButton = el('button', 'btn');
  var leaderboardButton = el('button', 'btn');
  leaderboardButton.innerHTML = '♛&nbsp; GLOBAL LEADERBOARD <span class="arr">→</span>';
  if (menuButtons) {
    menuButtons.appendChild(accountButton);
    menuButtons.appendChild(leaderboardButton);
  }

  var statusLine = el('p', 'online-status');
  var menuSide = document.querySelector('#scr-menu .menu-side');
  if (menuSide) menuSide.appendChild(statusLine);

  function refreshAccountUi() {
    if (state.player) {
      accountButton.innerHTML = '⬡&nbsp; ' + escapeHtml(state.player.username.toUpperCase()) +
        ' · PROFILE <span class="arr">→</span>';
      statusLine.innerHTML = 'Online as <b>' + escapeHtml(state.player.username) +
        '</b> — scores submit automatically.';
    } else if (state.backendReachable === false) {
      accountButton.innerHTML = '⬡&nbsp; LOGIN / REGISTER <span class="arr">→</span>';
      statusLine.innerHTML = '<span class="off">Backend offline</span> — playing locally, ' +
        'progress still saves on this device.';
    } else {
      accountButton.innerHTML = '⬡&nbsp; LOGIN / REGISTER <span class="arr">→</span>';
      statusLine.textContent = 'Log in to submit scores to the global leaderboard.';
    }
  }

  /* ---------------------------------------------------------------
   * Overlay screens (auth / profile / leaderboard)
   * ------------------------------------------------------------- */
  var overlay = el('div', 'online-overlay');
  var panel = el('div', 'online-panel');
  panel.setAttribute('role', 'dialog');
  panel.setAttribute('aria-modal', 'true');
  overlay.appendChild(panel);
  document.body.appendChild(overlay);

  function openPanel(wide) {
    panel.className = 'online-panel' + (wide ? ' wide' : '');
    overlay.classList.add('on');
    var firstInput = panel.querySelector('input');
    if (firstInput) setTimeout(function () { firstInput.focus(); }, 60);
  }
  function closePanel() {
    overlay.classList.remove('on');
  }
  overlay.addEventListener('click', function (event) {
    if (event.target === overlay) closePanel();
  });

  // Keep game keyboard controls out of form fields / the overlay:
  // typing "a"/"d"/space in a password must not move the runner, and
  // Enter on the menu must not start the game while logging in.
  document.addEventListener('keydown', function (event) {
    var inField = event.target && /^(INPUT|TEXTAREA|SELECT)$/.test(event.target.tagName);
    if (overlay.classList.contains('on')) {
      if (event.code === 'Escape') closePanel();
      event.stopPropagation();
    } else if (inField) {
      event.stopPropagation();
    }
  }, true);
  document.addEventListener('keyup', function (event) {
    if (overlay.classList.contains('on')) event.stopPropagation();
  }, true);

  function closeButton() {
    var button = el('button', 'btn center', '← BACK TO MENU');
    button.type = 'button';
    button.addEventListener('click', closePanel);
    return button;
  }

  function errorBox() {
    var box = el('p', 'online-error');
    box.setAttribute('role', 'alert');
    return {
      node: box,
      show: function (error) {
        var messages = [];
        if (error && error.fieldErrors) {
          Object.keys(error.fieldErrors).forEach(function (field) {
            messages.push(error.fieldErrors[field]);
          });
        }
        box.textContent = messages.length ? messages.join(' ') :
          ((error && error.message) || 'Something went wrong. Please try again.');
        box.classList.add('on');
      },
      hide: function () { box.classList.remove('on'); }
    };
  }

  function setBusy(button, busy, busyText, normalText) {
    button.disabled = busy;
    button.textContent = busy ? busyText : normalText;
  }

  /* ------------------------- Auth screen ------------------------- */
  function showAuth(initialTab) {
    panel.innerHTML = '';
    panel.appendChild(el('h2', null, 'RUNNER ACCOUNT'));
    panel.appendChild(el('p', 'sub',
      'Log in to submit scores and appear on the global leaderboard. ' +
      'The game is fully playable without an account.'));

    var tabs = el('div', 'online-tabs');
    var loginTab = el('button', null, 'LOGIN');
    var registerTab = el('button', null, 'REGISTER');
    loginTab.type = registerTab.type = 'button';
    tabs.appendChild(loginTab);
    tabs.appendChild(registerTab);
    panel.appendChild(tabs);

    var errors = errorBox();
    panel.appendChild(errors.node);

    var form = el('form');
    form.noValidate = true;

    function field(labelText, input, hint) {
      var wrap = el('div', 'online-field');
      var label = el('label', null, labelText);
      label.htmlFor = input.id;
      wrap.appendChild(label);
      wrap.appendChild(input);
      if (hint) wrap.appendChild(el('p', 'hint', hint));
      return wrap;
    }
    function textInput(id, type, autocomplete, placeholder) {
      var input = el('input');
      input.id = id;
      input.type = type;
      input.autocomplete = autocomplete;
      input.placeholder = placeholder;
      input.required = true;
      return input;
    }

    var usernameInput = textInput('online-username', 'text', 'username', 'e.g. neon_runner');
    var emailInput = textInput('online-email', 'email', 'email', 'you@example.com');
    var passwordInput = textInput('online-password', 'password', 'current-password', 'Your password');
    var emailField = field('EMAIL', emailInput);

    form.appendChild(field('USERNAME', usernameInput, '3–30 characters: letters, numbers, underscores.'));
    form.appendChild(emailField);
    form.appendChild(field('PASSWORD', passwordInput, 'At least 8 characters. Stored only as a BCrypt hash.'));

    var actions = el('div', 'online-actions');
    var submit = el('button', 'btn primary center');
    submit.type = 'submit';
    actions.appendChild(submit);
    actions.appendChild(closeButton());
    form.appendChild(actions);
    panel.appendChild(form);

    var mode = initialTab === 'register' ? 'register' : 'login';
    function renderMode() {
      loginTab.classList.toggle('on', mode === 'login');
      registerTab.classList.toggle('on', mode === 'register');
      emailField.style.display = mode === 'register' ? '' : 'none';
      emailInput.required = mode === 'register';
      passwordInput.autocomplete = mode === 'register' ? 'new-password' : 'current-password';
      submit.textContent = mode === 'register' ? 'CREATE ACCOUNT' : 'LOGIN';
      errors.hide();
    }
    loginTab.addEventListener('click', function () { mode = 'login'; renderMode(); });
    registerTab.addEventListener('click', function () { mode = 'register'; renderMode(); });
    renderMode();

    form.addEventListener('submit', function (event) {
      event.preventDefault();
      errors.hide();
      var isRegister = mode === 'register';
      var body = {
        username: usernameInput.value.trim(),
        password: passwordInput.value
      };
      if (isRegister) body.email = emailInput.value.trim();

      setBusy(submit, true, isRegister ? 'CREATING ACCOUNT…' : 'LOGGING IN…',
        isRegister ? 'CREATE ACCOUNT' : 'LOGIN');
      apiPost(isRegister ? '/api/auth/register' : '/api/auth/login', body)
        .then(function (player) {
          state.player = player;
          passwordInput.value = '';
          refreshAccountUi();
          closePanel();
          showToast(isRegister
            ? 'Welcome to the simulation, ' + player.username + '. Account created and logged in.'
            : 'Welcome back, ' + player.username + '.');
        })
        .catch(function (error) {
          errors.show(error);
          refreshAccountUi();
        })
        .then(function () {
          setBusy(submit, false, '', isRegister ? 'CREATE ACCOUNT' : 'LOGIN');
        });
    });

    openPanel(false);
  }

  /* ------------------------ Profile screen ----------------------- */
  function showProfile() {
    panel.innerHTML = '';
    panel.appendChild(el('h2', null, 'RUNNER PROFILE'));
    panel.appendChild(el('p', 'sub', 'Loading your online record…'));
    openPanel(false);

    Promise.all([
      api('/api/scores/my/best'),
      api('/api/scores/my')
    ]).then(function (results) {
      var best = results[0];
      var history = results[1] || [];
      panel.innerHTML = '';
      panel.appendChild(el('h2', null, state.player.username.toUpperCase()));
      panel.appendChild(el('p', 'sub', state.player.email));

      var lines = el('div', 'score-lines');
      lines.innerHTML =
        '<div><span>Online best score</span><b>' + Number(best.bestScore).toLocaleString() + '</b></div>' +
        '<div><span>Highest sector completed</span><b>' +
          (best.highestLevelCompleted ? best.highestLevelCompleted + ' / 5' : '—') + '</b></div>' +
        '<div><span>Scores submitted</span><b>' + history.length + '</b></div>';
      panel.appendChild(lines);

      if (history.length) {
        panel.appendChild(el('p', 'sub', 'Recent submissions'));
        var list = el('div', 'online-history');
        history.slice(0, 5).forEach(function (score) {
          var row = el('div');
          var when = new Date(score.completedAt).toLocaleString();
          row.innerHTML = '<span>Sector ' + score.highestLevelCompleted + ' · ◆ ' +
            score.crystalsCollected + ' · ' + escapeHtml(when) + '</span><b>' +
            Number(score.score).toLocaleString() + '</b>';
          list.appendChild(row);
        });
        panel.appendChild(list);
      }

      var actions = el('div', 'online-actions');
      var board = el('button', 'btn center', '♛ GLOBAL LEADERBOARD');
      board.type = 'button';
      board.addEventListener('click', function () { showLeaderboard(0); });
      var logout = el('button', 'btn center', 'LOGOUT');
      logout.type = 'button';
      logout.addEventListener('click', function () {
        setBusy(logout, true, 'LOGGING OUT…', 'LOGOUT');
        apiPost('/api/auth/logout')
          .catch(function () { /* even if the server is gone, log out locally */ })
          .then(function () {
            state.player = null;
            refreshAccountUi();
            closePanel();
            showToast('Logged out. Your local progress is still saved on this device.');
          });
      });
      actions.appendChild(board);
      actions.appendChild(logout);
      actions.appendChild(closeButton());
      panel.appendChild(actions);
    }).catch(function (error) {
      panel.innerHTML = '';
      panel.appendChild(el('h2', null, 'RUNNER PROFILE'));
      var errors = errorBox();
      errors.show(error);
      panel.appendChild(errors.node);
      var actions = el('div', 'online-actions');
      actions.appendChild(closeButton());
      panel.appendChild(actions);
      refreshAccountUi();
    });
  }

  /* ----------------------- Leaderboard screen -------------------- */
  function showLeaderboard(page) {
    state.leaderboardPage = page;
    panel.innerHTML = '';
    panel.appendChild(el('h2', null, 'GLOBAL LEADERBOARD'));
    panel.appendChild(el('p', 'sub', 'Loading the fastest runners in the simulation…'));
    openPanel(true);

    api('/api/leaderboard?page=' + page + '&size=10')
      .then(function (data) {
        state.leaderboardTotalPages = data.totalPages;
        panel.innerHTML = '';
        panel.appendChild(el('h2', null, 'GLOBAL LEADERBOARD'));
        panel.appendChild(el('p', 'sub',
          'Best score per runner. Ties go to whoever reached the score first.'));

        if (!data.content.length) {
          panel.appendChild(el('p', 'online-empty',
            'No scores submitted yet. Be the first runner on the board.'));
        } else {
          var table = el('table', 'online-table');
          var head = '<thead><tr><th>RANK</th><th>RUNNER</th>' +
            '<th class="num">BEST SCORE</th><th class="num">SECTOR</th></tr></thead>';
          var rows = data.content.map(function (entry) {
            var mine = state.player && entry.username === state.player.username;
            return '<tr' + (mine ? ' class="me"' : '') + '>' +
              '<td class="rank">#' + entry.rank + '</td>' +
              '<td>' + escapeHtml(entry.username) + (mine ? ' (you)' : '') + '</td>' +
              '<td class="num">' + Number(entry.bestScore).toLocaleString() + '</td>' +
              '<td class="num">' + entry.highestLevelCompleted + ' / 5</td></tr>';
          }).join('');
          table.innerHTML = head + '<tbody>' + rows + '</tbody>';
          panel.appendChild(table);
        }

        var pager = el('div', 'online-pager');
        var prev = el('button', 'btn center', '← PREV');
        var next = el('button', 'btn center', 'NEXT →');
        prev.type = next.type = 'button';
        prev.disabled = data.page <= 0;
        next.disabled = data.page + 1 >= data.totalPages;
        prev.addEventListener('click', function () { showLeaderboard(data.page - 1); });
        next.addEventListener('click', function () { showLeaderboard(data.page + 1); });
        pager.appendChild(prev);
        pager.appendChild(el('span', null,
          data.totalPages ? ('PAGE ' + (data.page + 1) + ' / ' + data.totalPages) : ''));
        pager.appendChild(next);
        panel.appendChild(pager);

        var actions = el('div', 'online-actions');
        actions.appendChild(closeButton());
        panel.appendChild(actions);
      })
      .catch(function (error) {
        panel.innerHTML = '';
        panel.appendChild(el('h2', null, 'GLOBAL LEADERBOARD'));
        var errors = errorBox();
        errors.show(error.status === 0
          ? new Error('Leaderboard unavailable: could not reach the game server. ' +
                      'The game itself remains fully playable offline.')
          : error);
        panel.appendChild(errors.node);
        var actions = el('div', 'online-actions');
        var retry = el('button', 'btn primary center', '↻ RETRY');
        retry.type = 'button';
        retry.addEventListener('click', function () { showLeaderboard(page); });
        actions.appendChild(retry);
        actions.appendChild(closeButton());
        panel.appendChild(actions);
        refreshAccountUi();
      });
  }

  accountButton.addEventListener('click', function () {
    if (state.player) showProfile();
    else showAuth('login');
  });
  leaderboardButton.addEventListener('click', function () { showLeaderboard(0); });

  /* ---------------------------------------------------------------
   * Automatic score submission.
   * The game dispatches "neon:game-ended" on sector completion,
   * victory and game over (see the two hooks in index.html).
   * ------------------------------------------------------------- */
  window.addEventListener('neon:game-ended', function (event) {
    var detail = event.detail || {};
    if (!state.player) {
      showToast('Score saved on this device. Log in to submit it to the global leaderboard.', true);
      return;
    }
    apiPost('/api/scores', {
      score: detail.score,
      highestLevelCompleted: detail.highestLevelCompleted,
      crystalsCollected: detail.crystalsCollected
    }).then(function () {
      showToast('Score submitted online for ' + state.player.username + ': ' +
        Number(detail.score).toLocaleString() + ' points.');
    }).catch(function (error) {
      if (error.status === 401) state.player = null;
      refreshAccountUi();
      showToast('Online score submission failed (' + error.message + ') ' +
        'Your score is saved on this device and the game remains fully playable offline.', true);
    });
  });

  /* ---------------------------------------------------------------
   * On load: restore the session from the HttpOnly cookie, if any.
   * A 401 simply means "guest"; a network failure means "offline".
   * Either way the game itself starts exactly as before.
   * ------------------------------------------------------------- */
  refreshAccountUi();
  api('/api/auth/me')
    .then(function (player) {
      state.player = player;
      refreshAccountUi();
    })
    .catch(function () {
      state.player = null;
      refreshAccountUi();
    });
})();
