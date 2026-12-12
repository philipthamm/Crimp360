const overviewSeconds = 5;
export const cameraTravelSeconds = 1.5;
const closeupSeconds = 4;

export class GripShowcase {
  constructor(grips, deep, random = Math.random) {
    this.grips = new Map();
    for (const grip of grips) {
      if (!this.grips.has(grip.label)) this.grips.set(grip.label, { pockets: [], remaining: [] });
      this.grips.get(grip.label).pockets.push(grip);
    }
    this.deep = deep;
    this.random = random;
    this.remainingGrips = [];
    this.recentGrips = [];
    this.overview();
  }

  overview() {
    this.phase = 'overview';
    this.seconds = overviewSeconds;
    this.preview = undefined;
  }

  nextGrip() {
    if (this.remainingGrips.length === 0) this.remainingGrips = [...this.grips.keys()];
    const candidates = this.remainingGrips.filter(label => !this.recentGrips.includes(label));
    const label = candidates[Math.floor(this.random() * candidates.length)];
    const group = this.grips.get(label);
    if (group.remaining.length === 0) group.remaining = [...group.pockets];
    const index = Math.floor(this.random() * group.remaining.length);
    this.selected = group.remaining[index];
  }

  update(delta, boardReady) {
    if (this.phase === 'turn') {
      if (boardReady) this.zoom();
      return;
    }
    this.seconds -= delta;
    if (this.seconds > 0.000001) return;
    switch (this.phase) {
      case 'overview':
        this.nextGrip();
        if (this.deep === this.selected.deep && boardReady) this.zoom();
        else {
          this.deep = this.selected.deep;
          this.phase = 'turn';
        }
        break;
      case 'zoom':
        this.phase = 'hold';
        this.seconds = closeupSeconds;
        break;
      case 'hold':
        this.phase = 'pullback';
        this.preview = undefined;
        this.seconds = cameraTravelSeconds;
        break;
      case 'pullback':
        this.overview();
        break;
    }
  }

  zoom() {
    this.phase = 'zoom';
    this.preview = this.selected;
    const { label } = this.selected;
    this.remainingGrips.splice(this.remainingGrips.indexOf(label), 1);
    const { remaining } = this.grips.get(label);
    remaining.splice(remaining.indexOf(this.selected), 1);
    this.recentGrips.unshift(label);
    this.recentGrips.length = Math.min(this.recentGrips.length, 3, this.grips.size - 1);
    this.seconds = cameraTravelSeconds;
  }
}
