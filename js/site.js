{
  const $ = (s, r = document) => r.querySelector(s), $$ = (s, r = document) => [...r.querySelectorAll(s)];
  const calm = matchMedia('(prefers-reduced-motion: reduce)').matches;

  // Navigation
  const nav = $('.nav'), menu = $('#menu');
  const tint = () => nav.classList.toggle('solid', scrollY > 40);
  addEventListener('scroll', tint, { passive: true }); tint();
  menu.addEventListener('click', () => menu.setAttribute('aria-expanded', nav.classList.toggle('open')));
  $$('nav a', nav).forEach(a => a.addEventListener('click', () => { nav.classList.remove('open'); menu.setAttribute('aria-expanded', false); }));

  // The working phone: its own tab bar and the list beside it stay in step
  const tour = $('.tour');
  if (tour) {
    const show = k => {
      $$('[data-tab]', tour).forEach(b => b.setAttribute('aria-selected', b.dataset.tab === k));
      $$('[data-pane]', tour).forEach(p => p.hidden = p.dataset.pane !== k);
    };
    $$('[data-tab]', tour).forEach(b => b.addEventListener('click', () => show(b.dataset.tab)));
    $$('.pick', tour).forEach(t => t.addEventListener('keydown', e => {
      const d = { ArrowRight: 1, ArrowLeft: -1 }[e.key]; if (!d) return;
      const b = $$('button', t), n = b[(b.indexOf(document.activeElement) + d + b.length) % b.length]; n.focus(); n.click();
    }));
    show('today');
  }

  // Liquid in the score orbs
  const orbs = $$('.orb').map(s => ({ p: $$('path', s), y: 150 - s.dataset.v * 1.5 }));
  const wave = (y, a, ph) => { let d = `M0 150V${y}`; for (let x = 0; x <= 150; x += 6) d += `L${x} ${(y + a * Math.sin(x / 26 + ph)).toFixed(1)}`; return d + 'V150Z'; };
  const pour = t => orbs.forEach((o, i) => { o.p[0].setAttribute('d', wave(o.y - 3, 5, t / 900 + i + 2)); o.p[1].setAttribute('d', wave(o.y, 5, -t / 700 + i)); });
  pour(0);
  if (orbs.length && !calm) {
    let on = false; const step = t => { pour(t); if (on) requestAnimationFrame(step); };
    const seen = new IntersectionObserver(e => { const was = on; on = e[0].isIntersecting; if (on && !was) requestAnimationFrame(step); });
    seen.observe($('.scores'));
  }

  // Lines from every source into the phone
  const flow = $('.flow');
  if (flow) {
    const svg = $('.wires', flow), draw = () => {
      const f = flow.getBoundingClientRect(), c = $('.phone', flow).getBoundingClientRect(); let d = '';
      const run = (els, left) => els.forEach((n, i) => {
        const r = $('img', n).getBoundingClientRect(), y1 = r.top + r.height / 2 - f.top, y2 = c.top - f.top + c.height * (.2 + .6 * i / (els.length - 1));
        const x1 = (left ? n.getBoundingClientRect().right + 8 : n.getBoundingClientRect().left - 8) - f.left, x2 = (left ? c.left - 3 : c.right + 3) - f.left, m = (x1 + x2) / 2;
        d += `<path stroke="${n.dataset.c}" d="M${x1} ${y1}C${m} ${y1} ${m} ${y2} ${x2} ${y2}"/><circle cx="${x2}" cy="${y2}" r="5" fill="${n.dataset.c}"/>`;
      });
      run($$('.ins .node', flow), true); run($$('.outs .node', flow), false); svg.innerHTML = d;
    };
    const size = new ResizeObserver(draw); size.observe(flow);
  }

  // Sideways gallery
  $$('.arrows button').forEach(b => b.addEventListener('click', () => $('.rail').scrollBy({ left: b.dataset.d * 284, behavior: calm ? 'auto' : 'smooth' })));

  // Enlarge a screen
  const box = $('dialog');
  if (box) {
    $$('.grid .phone').forEach(b => b.addEventListener('click', () => { const i = $('img', b), o = $('.phone img', box); o.src = i.src; o.alt = i.alt; box.showModal(); }));
    box.addEventListener('click', e => { if (e.target === box) box.close(); });
  }
}
