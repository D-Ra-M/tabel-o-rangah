/* Each edit replaces a row so queued writes retain a stable snapshot. */
window.createEditorRows = function (logic) {
  'use strict';
  const rows = new WeakMap();
  const ranks = new WeakMap();
  function edit(input) {
    const tr = input.closest('tr');
    const row = rows.get(tr);
    const grade = input.dataset.grade;
    if (grade !== undefined) {
      rows.set(tr, {...row, grades:{...row.grades, [grade]:logic.cleanNum(input.value)}});
    } else if (input.classList.contains('n-inp')) {
      rows.set(tr, {...row, n:logic.cleanNum(input.value)});
    } else {
      rows.set(tr, {...row, name:input.value});
    }
  }
  function restore(input) {
    const row = rows.get(input.closest('tr'));
    input.value = input.dataset.grade === undefined ? row.n : row.grades[input.dataset.grade];
    input.removeAttribute('aria-invalid');
  }
  function rank(tr, item, position) {
    ranks.set(tr, {item, position});
    if (!tr.firstChild) return;
    const cell = tr.querySelector('.row-num');
    const count = tr.querySelector('.total-count');
    const score = tr.querySelector('.total-score');
    if (count.textContent !== String(item.count)) count.textContent = item.count;
    if (score.textContent !== String(item.score)) score.textContent = item.score;
    if (cell.textContent !== String(item.place)) cell.textContent = item.place;
    for (let n = 1; n <= 3; n++) cell.classList.toggle('rank-place-' + n, item.medal === n);
    const context = ', строка ' + position;
    if (tr.dataset.context === context) return;
    tr.dataset.context = context;
    tr.querySelectorAll('[aria-label]').forEach(control => {
      if (!control.dataset.label) control.dataset.label = control.getAttribute('aria-label');
      control.setAttribute('aria-label', control.dataset.label + context);
    });
  }
  return {edit, restore, rank, rows, ranks};
};
