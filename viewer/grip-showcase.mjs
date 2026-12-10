const overviewSeconds = 0.60;
export const cameraTravelSeconds = 0.70;
const closeupSeconds = 2;

export class GripShowcase {
  constructor(grips, deep, random = Math.random) {
    this.grips = grips;
    this.deep = deep;
    this.random = random;
    this.remainingGrips = [];
    this.overview();
  }

  overview() {
    this.phase = 'overview';
    this.seconds = overviewSeconds;
    this.preview = undefined;
  }

  nextGrip() {
    if (this.remainingGrips.length === 0) this.remainingGrips = [...this.grips];
    const candidates = this.remainingGrips;
    const pick = Math.floor(this.random() * candidates.length);
    const index = candidates.length > 1 && candidates[pick] === this.selected
      ? (pick + 1) % candidates.length : pick;
    this.selected = candidates.splice(index, 1)[0];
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
    this.seconds = cameraTravelSeconds;
  }
}
