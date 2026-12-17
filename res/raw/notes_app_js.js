'use strict';
// M-o-nAr-c-h on your phone (notes, to-do, settings, backup): talks only to this TV (same origin). The code from the TV goes in a header on every call;
// note text is always shown with textContent, never as HTML.
(() => {
  const $ = (id) => document.getElementById(id);
  const status = $('status');
  let code = '';
  let editing = null; // id of the note being edited

  function say(msg, error) {
    status.textContent = msg;
    status.classList.toggle('error', !!error);
  }

  async function call(method, body, path = '/api/notes') {
    const res = await fetch(path, {
      method,
      headers: Object.assign({ 'X-Code': code }, body ? { 'Content-Type': 'application/json' } : {}),
      body: body ? JSON.stringify(body) : undefined,
      cache: 'no-store',
    });
    let data = {};
    try { data = await res.json(); } catch (e) { /* not JSON */ }
    if (!res.ok) throw new Error(data.error || 'The TV didn\'t answer. Is Notes still open on the TV?');
    return data;
  }

  function render(notes) {
    const list = $('list');
    list.replaceChildren();
    $('empty').hidden = notes.length > 0;
    for (const n of notes) {
      const li = document.createElement('li');
      const p = document.createElement('p');
      p.textContent = n.text;
      const meta = document.createElement('div');
      meta.className = 'meta';
      meta.textContent = (n.from ? n.from + ' · ' : '') + n.ago;
      const actions = document.createElement('div');
      actions.className = 'actions';
      const edit = document.createElement('button');
      edit.type = 'button';
      edit.className = 'quiet';
      edit.textContent = 'Edit';
      edit.setAttribute('aria-label', 'Edit note: ' + n.text.slice(0, 40));
      edit.addEventListener('click', () => startEdit(n));
      const del = document.createElement('button');
      del.type = 'button';
      del.className = 'danger';
      del.textContent = 'Delete';
      del.setAttribute('aria-label', 'Delete note: ' + n.text.slice(0, 40));
      del.addEventListener('click', () => remove(n, del));
      actions.append(edit, del);
      li.append(p, meta, actions);
      list.append(li);
    }
  }

  function startEdit(n) {
    editing = n.id;
    $('text').value = n.text;
    $('from').value = n.from;
    $('note-title').textContent = 'Edit note';
    $('save').textContent = 'Save changes';
    $('cancel').hidden = false;
    $('text').focus();
  }

  function stopEdit() {
    editing = null;
    $('note-form').reset();
    $('note-title').textContent = 'New note';
    $('save').textContent = 'Add note';
    $('cancel').hidden = true;
  }

  async function remove(n, button) {
    if (!confirm('Delete this note from the TV?')) return;
    button.disabled = true;
    try {
      render((await call('POST', { action: 'delete', id: n.id })).notes);
      if (editing === n.id) stopEdit();
      say('Deleted.');
    } catch (e) {
      button.disabled = false;
      say(e.message, true);
    }
  }

  $('unlock').addEventListener('submit', async (e) => {
    e.preventDefault();
    const input = $('code');
    if (!input.checkValidity()) { input.reportValidity(); return; }
    code = input.value.trim();
    say('Connecting…');
    try {
      render((await call('GET')).notes);
      renderTodo((await call('GET', null, '/api/todo')).items);
      $('unlock-step').hidden = true;
      $('notes-step').hidden = false;
      $('text').focus();
      say('Connected. New notes show on the TV straight away.');
    } catch (err) {
      code = '';
      input.setAttribute('aria-invalid', 'true');
      input.focus();
      say(err.message, true);
    }
  });
  $('code').addEventListener('input', (e) => e.target.removeAttribute('aria-invalid'));

  $('note-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const form = e.target;
    if (!form.checkValidity()) { form.reportValidity(); return; }
    const save = $('save');
    save.disabled = true;
    const body = { action: editing ? 'edit' : 'add', id: editing, text: $('text').value, from: $('from').value };
    try {
      render((await call('POST', body)).notes);
      const was = editing;
      stopEdit();
      say(was ? 'Saved.' : 'Added to the TV.');
      $('text').focus();
    } catch (err) {
      say(err.message, true);
    } finally {
      save.disabled = false;
    }
  });
  $('cancel').addEventListener('click', () => { stopEdit(); say(''); });

  // ---- Tabs: Notes | To-do | Settings | Backup (arrow keys move between them, selection follows focus) ----
  const tabs = [$('tab-notes'), $('tab-todo'), $('tab-settings'), $('tab-backup')];
  const panels = [$('panel-notes'), $('panel-todo'), $('panel-settings'), $('panel-backup')];
  function select(i, focus) {
    tabs.forEach((t, k) => {
      t.setAttribute('aria-selected', String(k === i));
      t.tabIndex = k === i ? 0 : -1;
      panels[k].hidden = k !== i;
    });
    if (focus) tabs[i].focus();
    say('');
    if (panels[i].id === 'panel-settings' && !settingsLoaded) loadSettings(); // once: reloading would drop unsaved edits
  }
  tabs.forEach((t, i) => {
    t.addEventListener('click', () => select(i, false));
    t.addEventListener('keydown', (e) => {
      const next = { ArrowRight: i + 1, ArrowLeft: i - 1, Home: 0, End: tabs.length - 1 }[e.key];
      if (next === undefined) return;
      e.preventDefault();
      select((next + tabs.length) % tabs.length, true);
    });
  });

  // ---- To-do ----
  let editingTodo = null;
  const todoCall = (body) => call(body ? 'POST' : 'GET', body, '/api/todo');

  function renderTodo(items) {
    const list = $('todo-list');
    list.replaceChildren();
    $('todo-empty').hidden = items.length > 0;
    for (const n of items) {
      const li = document.createElement('li');
      li.classList.toggle('done', n.done);
      const row = document.createElement('div');
      row.className = 'todo-row';
      const label = document.createElement('label');
      const box = document.createElement('input');
      box.type = 'checkbox';
      box.checked = n.done;
      box.addEventListener('change', () => tick(n, box));
      const what = document.createElement('span');
      what.className = 'what';
      what.textContent = n.text;
      label.append(box, what);
      if (n.for) {
        const who = document.createElement('span');
        who.className = 'who';
        who.textContent = 'for ' + n.for;
        label.append(who);
      }
      row.append(label);
      const actions = document.createElement('div');
      actions.className = 'actions';
      const edit = document.createElement('button');
      edit.type = 'button';
      edit.className = 'quiet';
      edit.textContent = 'Edit';
      edit.setAttribute('aria-label', 'Edit item: ' + n.text.slice(0, 40));
      edit.addEventListener('click', () => startTodoEdit(n));
      const del = document.createElement('button');
      del.type = 'button';
      del.className = 'danger';
      del.textContent = 'Delete';
      del.setAttribute('aria-label', 'Delete item: ' + n.text.slice(0, 40));
      del.addEventListener('click', () => removeTodo(n, del));
      actions.append(edit, del);
      li.append(row, actions);
      list.append(li);
    }
  }

  // Several quick ticks can answer out of order; only the newest answer redraws the list.
  let tickSeq = 0;
  async function tick(n, box) {
    box.disabled = true;
    const mine = ++tickSeq;
    try {
      const data = await todoCall({ action: 'done', id: n.id, done: box.checked });
      if (mine === tickSeq) renderTodo(data.items); else box.disabled = false;
      say(box.checked ? 'Ticked off.' : 'Back on the list.');
    } catch (e) {
      box.checked = !box.checked;
      box.disabled = false;
      say(e.message, true);
    }
  }

  function startTodoEdit(n) {
    editingTodo = n.id;
    $('todo-text').value = n.text;
    $('todo-for').value = n.for;
    $('todo-title').textContent = 'Edit item';
    $('todo-save').textContent = 'Save changes';
    $('todo-cancel').hidden = false;
    $('todo-text').focus();
  }

  function stopTodoEdit() {
    editingTodo = null;
    $('todo-form').reset();
    $('todo-title').textContent = 'New item';
    $('todo-save').textContent = 'Add item';
    $('todo-cancel').hidden = true;
  }

  async function removeTodo(n, button) {
    if (!confirm('Delete this item from the TV?')) return;
    button.disabled = true;
    try {
      renderTodo((await todoCall({ action: 'delete', id: n.id })).items);
      if (editingTodo === n.id) stopTodoEdit();
      say('Deleted.');
    } catch (e) {
      button.disabled = false;
      say(e.message, true);
    }
  }

  $('todo-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const form = e.target;
    if (!form.checkValidity()) { form.reportValidity(); return; }
    const save = $('todo-save');
    save.disabled = true;
    const body = { action: editingTodo ? 'edit' : 'add', id: editingTodo, text: $('todo-text').value, for: $('todo-for').value };
    try {
      renderTodo((await todoCall(body)).items);
      const was = editingTodo;
      stopTodoEdit();
      say(was ? 'Saved.' : 'Added to the TV.');
      $('todo-text').focus();
    } catch (err) {
      say(err.message, true);
    } finally {
      save.disabled = false;
    }
  });
  $('todo-cancel').addEventListener('click', () => { stopTodoEdit(); say(''); });

  // ---- Settings: look, weather, apps and inputs. The TV checks everything it gets. ----
  const settingsCall = (body) => call(body ? 'POST' : 'GET', body, '/api/settings');
  // insertBefore loses focus in browsers without moveBefore, so focus is put back on the pressed button
  const moveNode = (list, node, before) => (list.moveBefore ? list.moveBefore(node, before) : list.insertBefore(node, before));

  let settingsLoaded = false;
  async function loadSettings() {
    try { showSettings(await settingsCall()); settingsLoaded = true; } catch (e) { say(e.message, true); }
  }

  // ticks the look the TV really has, without rebuilding the radios (keeps focus and other edits)
  function markLook(id) {
    $('looks').querySelectorAll('input').forEach((r) => { r.checked = r.value === id; });
  }

  function showSettings(st) {
    const looks = $('looks');
    looks.querySelectorAll('label').forEach((l) => l.remove());
    for (const look of st.looks) {
      const label = document.createElement('label');
      const radio = document.createElement('input');
      radio.type = 'radio';
      radio.name = 'look';
      radio.value = look.id;
      radio.checked = look.id === st.look;
      radio.addEventListener('change', () => pickLook(look));
      label.append(radio, document.createTextNode(look.name));
      looks.append(label);
    }
    $('city').value = st.city;
    $('units').value = st.units;
    showApps(st.apps);
    showInputs(st.inputs);
  }

  async function pickLook(look) {
    try {
      await settingsCall({ action: 'look', look: look.id });
      say(look.name + ' is on the TV now.');
    } catch (e) {
      say(e.message, true);
      try { markLook((await settingsCall()).look); } catch (err) { /* the message above already says what went wrong */ }
    }
  }

  $('town-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const b = $('town-save');
    b.disabled = true;
    try {
      const st = await settingsCall({ action: 'town', city: $('city').value, units: $('units').value });
      $('city').value = st.city; // only the weather fields: unsaved app and input edits stay
      $('units').value = st.units;
      say('Weather settings saved.');
    } catch (err) { say(err.message, true); } finally { b.disabled = false; }
  });

  // one row per app: name, First and Hide switches, and Up / Down while it is marked First
  function appRow(a) {
    const li = document.createElement('li');
    li.dataset.pkg = a.pkg;
    const name = document.createElement('span');
    name.className = 'name';
    name.textContent = a.label;
    const opts = document.createElement('div');
    opts.className = 'opts';
    const first = check('First', a.favourite, 'Put ' + a.label + ' first on the home screen');
    const hide = check('Hide', a.hidden, 'Hide ' + a.label + ' from the home screen');
    first.input.classList.add('first');
    hide.input.classList.add('hide');
    first.input.addEventListener('change', () => { placeApp(li); say(''); });
    const move = moveButtons(li, a.label, () => $('apps-list'), (n) => n.querySelector('.first').checked);
    opts.append(first.label, hide.label, move);
    li.append(name, opts);
    syncMove(li, first.input.checked);
    return li;
  }

  function check(text, on, aria) {
    const label = document.createElement('label');
    const input = document.createElement('input');
    input.type = 'checkbox';
    input.checked = on;
    input.setAttribute('aria-label', aria);
    label.append(input, document.createTextNode(text));
    return { label, input };
  }

  function moveButtons(li, what, listOf, movable) {
    const box = document.createElement('div');
    box.className = 'move';
    for (const [text, dir] of [['Up', -1], ['Down', 1]]) {
      const b = document.createElement('button');
      b.type = 'button';
      b.className = 'quiet';
      b.textContent = text;
      b.setAttribute('aria-label', 'Move ' + what + ' ' + text.toLowerCase());
      b.addEventListener('click', () => {
        const list = listOf();
        const rows = [...list.children].filter(movable);
        const i = rows.indexOf(li), j = i + dir;
        if (i < 0 || j < 0 || j >= rows.length) return;
        moveNode(list, li, dir < 0 ? rows[j] : rows[j].nextSibling);
        b.focus();
        say(what + ' moved ' + text.toLowerCase() + ', now number ' + (j + 1) + '.');
      });
      box.append(b);
    }
    return box;
  }

  const syncMove = (li, on) => { li.querySelector('.move').hidden = !on; };

  // a row switched to First goes to the end of the First apps; switched off, it goes back among the rest
  function placeApp(li) {
    const list = $('apps-list');
    const on = li.querySelector('.first').checked;
    syncMove(li, on);
    const rows = [...list.children].filter((n) => n !== li);
    const firsts = rows.filter((n) => n.querySelector('.first').checked);
    if (on) {
      moveNode(list, li, firsts.length ? firsts[firsts.length - 1].nextSibling : list.firstChild);
    } else {
      const name = li.querySelector('.name').textContent.toLowerCase();
      const after = rows.find((n) => !n.querySelector('.first').checked && n.querySelector('.name').textContent.toLowerCase() > name);
      moveNode(list, li, after || null);
    }
    li.querySelector('.first').focus(); // moving the row can drop focus where moveBefore is missing
  }

  function showApps(apps) {
    $('apps-list').replaceChildren(...apps.map(appRow));
  }

  $('apps-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const rows = [...$('apps-list').children];
    const body = {
      action: 'apps',
      favourites: rows.filter((n) => n.querySelector('.first').checked).map((n) => n.dataset.pkg),
      hidden: rows.filter((n) => n.querySelector('.hide').checked).map((n) => n.dataset.pkg),
    };
    const b = $('apps-save');
    b.disabled = true;
    try {
      showApps((await settingsCall(body)).apps);
      say('Apps saved. The TV shows them next time you press Home.');
    } catch (err) { say(err.message, true); } finally { b.disabled = false; }
  });

  function inputRow(n) {
    const li = document.createElement('li');
    li.dataset.id = n.id;
    const field = document.createElement('div');
    field.className = 'field';
    const id = 'in-' + Math.random().toString(36).slice(2);
    const label = document.createElement('label');
    label.htmlFor = id;
    label.textContent = n.port;
    const input = document.createElement('input');
    input.id = id;
    input.type = 'text';
    input.maxLength = 40;
    input.autocomplete = 'off';
    input.value = n.custom;
    input.placeholder = n.name;
    input.className = 'in-name';
    field.append(label, input);
    const opts = document.createElement('div');
    opts.className = 'opts';
    const hide = check('Hide', n.hidden, 'Hide ' + n.port);
    hide.input.classList.add('hide');
    opts.append(hide.label, moveButtons(li, n.port, () => $('inputs-list'), () => true));
    li.append(field, opts);
    return li;
  }

  function showInputs(inputs) {
    $('inputs-list').replaceChildren(...inputs.map(inputRow));
  }

  $('inputs-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const inputs = [...$('inputs-list').children].map((n) => ({
      id: n.dataset.id, name: n.querySelector('.in-name').value, hidden: n.querySelector('.hide').checked,
    }));
    const b = $('inputs-save');
    b.disabled = true;
    try {
      showInputs((await settingsCall({ action: 'inputs', inputs })).inputs);
      say('Inputs saved.');
    } catch (err) { say(err.message, true); } finally { b.disabled = false; }
  });

  // ---- Backup: a file with the TV's settings, notes and to-dos; restore replaces them ----
  const day = (ms) => new Date(ms).toLocaleDateString(undefined, { day: 'numeric', month: 'long', year: 'numeric' });

  $('backup-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const button = $('backup-save');
    button.disabled = true;
    try {
      const data = await call('GET', null, '/api/backup');
      const url = URL.createObjectURL(new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' }));
      const a = document.createElement('a');
      a.href = url;
      a.download = 'monarch-backup-' + new Date().toISOString().slice(0, 10) + '.json';
      a.click();
      setTimeout(() => URL.revokeObjectURL(url), 10000);
      say('Backup saved to this phone\'s downloads.');
    } catch (err) {
      say(err.message, true);
    } finally {
      button.disabled = false;
    }
  });

  let pending = null; // the backup text waiting for the Replace button
  const dialog = $('restore-confirm');

  $('restore-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const input = $('restore-file');
    if (!input.checkValidity()) { input.reportValidity(); return; }
    const file = input.files[0];
    if (file.size > 1024 * 1024) { say('That file is too big to be a M-o-nAr-c-h backup.', true); return; }
    let text, b;
    try {
      text = await file.text();
      b = JSON.parse(text);
    } catch (err) { b = null; }
    if (!b || b.kind !== 'monarch-backup') { say('That file isn\'t a M-o-nAr-c-h backup.', true); return; }
    // counted the way the TV keeps them: blank ones dropped, 20 at most
    const kept = (list) => Array.isArray(list)
      ? Math.min(20, list.filter((n) => n && typeof n.text === 'string' && n.text.trim()).length) : 0;
    const notes = kept(b.notes), todo = kept(b.todo);
    $('restore-confirm-text').textContent = 'The backup from ' + (b.made ? day(b.made) : 'an unknown date') + ' has ' +
      notes + (notes === 1 ? ' note' : ' notes') + ' and ' + todo + (todo === 1 ? ' to-do' : ' to-dos') +
      '. It replaces the settings, notes and to-dos on this TV now.';
    pending = text;
    dialog.showModal();
  });

  dialog.addEventListener('close', async () => {
    const choice = dialog.returnValue;
    dialog.returnValue = '';
    const text = pending;
    pending = null;
    if (choice !== 'restore' || !text) { say('Nothing was changed.'); return; }
    const button = $('restore-go');
    button.disabled = true;
    say('Restoring…');
    try {
      const res = await fetch('/api/restore', {
        method: 'POST', headers: { 'X-Code': code, 'Content-Type': 'application/json' }, body: text, cache: 'no-store',
      });
      let data = {};
      try { data = await res.json(); } catch (err) { /* not JSON */ }
      if (!res.ok) throw new Error(data.error || 'The TV didn\'t answer. Is Notes still open on the TV?');
      // nothing is changed until someone at the TV says yes
      say('Waiting for a yes on the TV: choose Restore there (2 minutes at most).');
      const until = Date.now() + 130_000;
      let state = data.state;
      while (state === 'waiting' || state === 'applying') {
        if (Date.now() > until) { state = 'expired'; break; }
        await new Promise((r) => setTimeout(r, 1500));
        const r = await fetch('/api/restore', {
          headers: { 'X-Code': code }, cache: 'no-store',
          // older phone browsers lack AbortSignal.timeout: they just wait without a per-request limit
          signal: AbortSignal.timeout ? AbortSignal.timeout(5000) : undefined,
        });
        const s = await r.json();
        state = s.state;
        if (state === 'failed') throw new Error(s.error || 'The TV couldn\'t restore it.');
      }
      if (state === 'refused') { say('Not restored: it was turned down on the TV. Nothing was changed.'); return; }
      if (state !== 'done') { say('Nobody answered on the TV in time. Nothing was changed.'); return; }
      render((await call('GET')).notes);
      renderTodo((await todoCall()).items);
      $('restore-form').reset();
      say('Restored. Press Home on the TV to see it.');
    } catch (err) {
      // a timed-out or failed request (TimeoutError, TypeError) means the link went away
      const gone = err.name === 'TimeoutError' || err.name === 'TypeError' || err.name === 'SyntaxError';
      say(gone ? 'The TV stopped answering. Is Notes still open on the TV?' : err.message, true);
    } finally {
      button.disabled = false;
    }
  });
})();
