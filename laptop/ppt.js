// Bridge to PowerPoint: keeps one PowerShell helper running and talks to it line by line.
const { spawn } = require('child_process');
const path = require('path');

class PowerPoint {
  constructor(onChange) {
    this.available = process.platform === 'win32';
    this.onChange = onChange;
    this.state = { running: false };
    this.titles = [];
    this.thumbDir = null;
    this.thumbKey = '';
    this.queue = [];
    this.buf = '';
    this.last = '';
    if (this.available) {
      this.start();
      this.poller = setInterval(() => { if (!this.queue.length) this.call('state'); }, 800);
    }
  }

  start() {
    this.proc = spawn(
      'powershell.exe',
      ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-File', path.join(__dirname, 'ppt-helper.ps1')],
      { windowsHide: true }
    );
    this.proc.stdout.setEncoding('utf8');
    this.proc.stdout.on('data', (d) => {
      this.buf += d;
      let i;
      while ((i = this.buf.indexOf('\n')) >= 0) {
        const line = this.buf.slice(0, i).trim();
        this.buf = this.buf.slice(i + 1);
        if (!line) continue;
        const job = this.queue.shift();
        let r;
        try { r = JSON.parse(line); } catch { r = { ok: false, error: 'Unreadable reply from the PowerPoint helper' }; }
        this.ingest(r);
        if (job && !job.done) { job.done = true; clearTimeout(job.timer); job.resolve(r); }
      }
    });
    this.proc.stderr.on('data', (d) => process.env.DEBUG && console.error('[ppt]', String(d).trim()));
    this.proc.on('exit', () => {
      this.proc = null;
      for (const job of this.queue.splice(0)) if (!job.done) job.resolve({ ok: false, error: 'PowerPoint helper stopped' });
      setTimeout(() => this.start(), 2000);
    });
  }

  call(cmd, extra = {}) {
    return new Promise((resolve) => {
      if (!this.proc) return resolve({ ok: false, error: 'PowerPoint control is only available on Windows' });
      const job = { resolve, done: false };
      // A PowerPoint dialog can block automation; never leave the phone waiting forever.
      job.timer = setTimeout(() => { if (!job.done) { job.done = true; resolve({ ok: false, error: 'PowerPoint is busy (is a dialog open?)' }); } }, 8000);
      this.queue.push(job);
      this.proc.stdin.write(JSON.stringify({ cmd, ...extra }) + '\n');
    });
  }

  ingest(r) {
    if (!r || !r.state) return;
    const s = r.state;
    if (s.titles) this.titles = s.titles;
    if (r.thumbs) { this.thumbDir = r.thumbs.dir; this.thumbKey = s.key; }
    this.state = s;
    if (s.key && s.key !== this.thumbKey && !this.exporting) {
      this.exporting = true;
      this.call('thumbs').finally(() => { this.exporting = false; this.emitIfChanged(true); });
    }
    if (!s.hasPresentation) { this.thumbDir = null; this.thumbKey = ''; }
    this.emitIfChanged();
  }

  emitIfChanged(force = false) {
    const sig = JSON.stringify([this.state.slide, this.state.clickIndex, this.state.clickCount, this.state.blank, this.state.inShow,
      this.state.key, this.state.running, this.state.hasPresentation, this.state.ended, this.thumbDir]);
    if (force || sig !== this.last) { this.last = sig; this.onChange(); }
  }
}

module.exports = { PowerPoint };
