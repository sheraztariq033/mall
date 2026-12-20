// tslint:disable
/* eslint-disable */
import React, {useCallback, useEffect, useRef, useState} from 'react';
import {Check, Eraser, RotateCw, Sparkles, Trash2} from 'lucide-react';
import {
  DRAW_STAMPS,
  DRAW_SWATCHES,
  getConfig,
  TARGET_ITEMS,
  TargetItemId,
  THEME,
} from './constants';
import {gameAudio, MenuOverlay} from './utils/helper';

export interface ForgeryArtwork {
  itemId: TargetItemId;
  dataUrl: string;
  title: string;
  coverage: number; // 0..100
  humorScore: number; // 0..100
  colorCount: number;
  stampCount: number;
}

function drawTemplateOutline(
  ctx: CanvasRenderingContext2D,
  itemId: TargetItemId,
  w: number,
  h: number,
) {
  ctx.save();
  ctx.fillStyle = '#FFFFFF';
  ctx.fillRect(0, 0, w, h);

  // Subtle graph grid lines
  ctx.strokeStyle = '#EFE9DD';
  ctx.lineWidth = 1;
  for (let x = 28; x < w; x += 28) {
    ctx.beginPath();
    ctx.moveTo(x, 0);
    ctx.lineTo(x, h);
    ctx.stroke();
  }
  for (let y = 28; y < h; y += 28) {
    ctx.beginPath();
    ctx.moveTo(0, y);
    ctx.lineTo(w, y);
    ctx.stroke();
  }

  ctx.strokeStyle = '#B8B0A0';
  ctx.lineWidth = 3;
  ctx.setLineDash([8, 6]);
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';

  const cx = w / 2;
  const cy = h / 2;

  if (itemId === 'sneaker') {
    ctx.beginPath();
    ctx.moveTo(cx - 125, cy + 55);
    ctx.lineTo(cx + 125, cy + 55);
    ctx.quadraticCurveTo(cx + 140, cy + 32, cx + 100, cy + 12);
    ctx.lineTo(cx + 35, cy - 8);
    ctx.lineTo(cx + 10, cy - 75);
    ctx.lineTo(cx - 95, cy - 75);
    ctx.lineTo(cx - 115, cy + 20);
    ctx.closePath();
    ctx.stroke();
  } else if (itemId === 'handbag') {
    // Handle arch
    ctx.beginPath();
    ctx.arc(cx, cy - 42, 48, Math.PI, 0, false);
    ctx.stroke();
    // Trapezoid bag body
    ctx.beginPath();
    ctx.moveTo(cx - 92, cy - 38);
    ctx.lineTo(cx + 92, cy - 38);
    ctx.lineTo(cx + 114, cy + 82);
    ctx.lineTo(cx - 114, cy + 82);
    ctx.closePath();
    ctx.stroke();
  } else {
    // Strap
    ctx.beginPath();
    ctx.roundRect(cx - 34, cy - 118, 68, 236, 14);
    ctx.stroke();
    // Round bezel dial
    ctx.fillStyle = '#FFFFFF';
    ctx.beginPath();
    ctx.arc(cx, cy, 74, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();
  }
  ctx.setLineDash([]);
  ctx.restore();
}

function pickComedyTitle(
  itemId: TargetItemId,
  coverage: number,
  stamps: number,
): string {
  const meta = TARGET_ITEMS.find((t) => t.id === itemId)!;
  const pool =
    coverage >= 26
      ? meta.comedyTitles.masterpiece
      : coverage >= 10 || stamps >= 1
      ? meta.comedyTitles.decent
      : meta.comedyTitles.chaotic;
  return pool[Math.floor(Math.random() * pool.length)];
}

export function ForgeryModal({
  itemId,
  onComplete,
}: {
  itemId: TargetItemId;
  onComplete: (art: ForgeryArtwork) => void;
}) {
  const meta = TARGET_ITEMS.find((t) => t.id === itemId)!;
  const drawTimeTotal = getConfig('drawTimeSeconds');

  const canvasRef = useRef<HTMLCanvasElement>(null);
  const strokesCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const drawingRef = useRef(false);
  const lastPtRef = useRef<{x: number; y: number} | null>(null);
  const finishedRef = useRef(false);
  const usedColorsRef = useRef<Set<string>>(new Set([DRAW_SWATCHES[0].color]));
  const stampCountRef = useRef(0);
  const strokeCountRef = useRef(0);

  const [color, setColor] = useState<string>(DRAW_SWATCHES[0].color);
  const [brushSize, setBrushSize] = useState<number>(12);
  const [isEraser, setIsEraser] = useState(false);
  const [activeStamp, setActiveStamp] = useState<string | null>(null);
  const [timeLeft, setTimeLeft] = useState(drawTimeTotal);
  const [coveragePct, setCoveragePct] = useState(0);

  const cw = 360;
  const ch = 260;

  // Initialize blank stroke layer & base template
  useEffect(() => {
    const strokeCanvas = document.createElement('canvas');
    strokeCanvas.width = cw;
    strokeCanvas.height = ch;
    strokesCanvasRef.current = strokeCanvas;

    const ctx = canvasRef.current?.getContext('2d');
    if (ctx) {
      drawTemplateOutline(ctx, itemId, cw, ch);
    }
  }, [itemId]);

  const redrawComposite = useCallback(() => {
    const ctx = canvasRef.current?.getContext('2d');
    const strokeCanvas = strokesCanvasRef.current;
    if (!ctx || !strokeCanvas) return;
    drawTemplateOutline(ctx, itemId, cw, ch);
    ctx.drawImage(strokeCanvas, 0, 0);
  }, [itemId]);

  const measureCoverage = useCallback((): number => {
    const strokeCanvas = strokesCanvasRef.current;
    if (!strokeCanvas) return 0;
    const sctx = strokeCanvas.getContext('2d');
    if (!sctx) return 0;
    try {
      const data = sctx.getImageData(0, 0, cw, ch).data;
      let filled = 0;
      const step = 4; // sample every 4th pixel for speed
      let total = 0;
      for (let y = 0; y < ch; y += step) {
        for (let x = 0; x < cw; x += step) {
          total++;
          if (data[(y * cw + x) * 4 + 3] > 30) filled++;
        }
      }
      // Map ~28% pixel fill -> 100% forgery coverage score
      return Math.min(100, Math.round((filled / Math.max(1, total)) * 360));
    } catch {
      return Math.min(100, strokeCountRef.current * 4);
    }
  }, []);

  const finalize = useCallback(() => {
    if (finishedRef.current) return;
    finishedRef.current = true;
    const strokeCanvas = strokesCanvasRef.current;
    const cov = measureCoverage();

    // If player left it totally blank, slap a hilarious emergency doodle
    if (cov < 2 && strokeCanvas) {
      const sctx = strokeCanvas.getContext('2d');
      if (sctx) {
        sctx.strokeStyle = DRAW_SWATCHES[0].color;
        sctx.lineWidth = 10;
        sctx.lineCap = 'round';
        sctx.beginPath();
        sctx.arc(cw / 2, ch / 2, 42, 0.2, Math.PI * 1.85);
        sctx.stroke();
        sctx.fillStyle = THEME.ink;
        sctx.font = 'bold 34px sans-serif';
        sctx.textAlign = 'center';
        sctx.fillText('?!', cw / 2, ch / 2 + 12);
        redrawComposite();
      }
    }

    // Export transparent sticker thumbnail (only the strokes, no white bg!)
    // so it floats cleanly inside the glass VIP Display Case!
    let dataUrl = '';
    if (strokeCanvas) {
      try {
        dataUrl = strokeCanvas.toDataURL('image/png');
      } catch {
        dataUrl = '';
      }
    }

    const finalCov = Math.max(4, cov);
    const colorsUsed = usedColorsRef.current.size;
    const humorScore = Math.min(
      100,
      Math.round(
        35 +
          colorsUsed * 12 +
          Math.min(3, stampCountRef.current) * 14 +
          (finalCov > 8 && finalCov < 75 ? 18 : 6),
      ),
    );
    const title = pickComedyTitle(itemId, finalCov, stampCountRef.current);
    gameAudio.playConfirmSelect();
    onComplete({
      itemId,
      dataUrl,
      title,
      coverage: finalCov,
      humorScore,
      colorCount: colorsUsed,
      stampCount: stampCountRef.current,
    });
  }, [itemId, measureCoverage, onComplete, redrawComposite]);

  // Countdown timer
  useEffect(() => {
    const id = window.setInterval(() => {
      setTimeLeft((prev) => {
        if (prev <= 1) {
          window.clearInterval(id);
          window.setTimeout(() => finalize(), 0);
          return 0;
        }
        return prev - 1;
      });
    }, 1000);
    return () => window.clearInterval(id);
  }, [finalize]);

  const getLocalPt = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const rect = e.currentTarget.getBoundingClientRect();
    return {
      x: ((e.clientX - rect.left) / Math.max(1, rect.width)) * cw,
      y: ((e.clientY - rect.top) / Math.max(1, rect.height)) * ch,
    };
  };

  const applyStamp = (x: number, y: number, stampId: string) => {
    const sctx = strokesCanvasRef.current?.getContext('2d');
    const stamp = DRAW_STAMPS.find((s) => s.id === stampId);
    if (!sctx || !stamp) return;
    sctx.save();
    sctx.font = 'bold 42px sans-serif';
    sctx.textAlign = 'center';
    sctx.textBaseline = 'middle';
    sctx.fillStyle = stamp.color;
    sctx.translate(x, y);
    sctx.rotate((Math.random() - 0.5) * 0.45);
    sctx.fillText(stamp.label, 0, 0);
    sctx.restore();
    stampCountRef.current += 1;
    gameAudio.playCrispClick();
    redrawComposite();
    setCoveragePct(measureCoverage());
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLCanvasElement>) => {
    e.stopPropagation();
    const pt = getLocalPt(e);
    if (activeStamp) {
      applyStamp(pt.x, pt.y, activeStamp);
      return;
    }
    drawingRef.current = true;
    lastPtRef.current = pt;
    try {
      e.currentTarget.setPointerCapture(e.pointerId);
    } catch {}
    const sctx = strokesCanvasRef.current?.getContext('2d');
    if (sctx) {
      sctx.save();
      sctx.globalCompositeOperation = isEraser
        ? 'destination-out'
        : 'source-over';
      sctx.fillStyle = color;
      sctx.beginPath();
      sctx.arc(pt.x, pt.y, brushSize / 2, 0, Math.PI * 2);
      sctx.fill();
      sctx.restore();
      if (!isEraser) usedColorsRef.current.add(color);
      strokeCountRef.current += 1;
      gameAudio.playCrispClick();
      redrawComposite();
    }
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (!drawingRef.current || activeStamp) return;
    e.stopPropagation();
    const pt = getLocalPt(e);
    const prev = lastPtRef.current ?? pt;
    const sctx = strokesCanvasRef.current?.getContext('2d');
    if (sctx) {
      sctx.save();
      sctx.globalCompositeOperation = isEraser
        ? 'destination-out'
        : 'source-over';
      sctx.strokeStyle = color;
      sctx.lineWidth = brushSize;
      sctx.lineCap = 'round';
      sctx.lineJoin = 'round';
      sctx.beginPath();
      sctx.moveTo(prev.x, prev.y);
      sctx.lineTo(pt.x, pt.y);
      sctx.stroke();
      sctx.restore();
      redrawComposite();
    }
    lastPtRef.current = pt;
  };

  const endDraw = () => {
    if (!drawingRef.current) return;
    drawingRef.current = false;
    lastPtRef.current = null;
    setCoveragePct(measureCoverage());
  };

  const clearCanvas = () => {
    const sctx = strokesCanvasRef.current?.getContext('2d');
    if (!sctx) return;
    sctx.clearRect(0, 0, cw, ch);
    stampCountRef.current = 0;
    strokeCountRef.current = 0;
    setCoveragePct(0);
    redrawComposite();
    gameAudio.playCrispClick();
  };

  return (
    <MenuOverlay tone="neutral" zIndex={50} backdropClassName="bg-[#1D2233]/80">
      <div
        className="w-full max-w-[520px] max-h-[calc(100dvh-16px)] overflow-y-auto flex flex-col items-center rounded-2xl border-[4px] border-[#1D2233] bg-[#FFFBF2] shadow-[0_8px_0_#1D2233] p-4 [@media(max-height:450px)]:p-2.5 gap-2.5 [@media(max-height:450px)]:gap-1.5 text-[#1D2233]"
        style={{fontFamily: THEME.bodyFont}}>
        {/* Header bar */}
        <div className="w-full flex items-center justify-between gap-2">
          <div className="flex items-center gap-2 min-w-0">
            <span
              className="px-2.5 py-0.5 rounded-full text-xs font-black text-white border-2 border-[#1D2233] shrink-0"
              style={{backgroundColor: meta.accent, fontFamily: THEME.displayFont}}>
              FITTING ROOM
            </span>
            <h2
              className="text-lg [@media(max-height:450px)]:text-base font-black truncate"
              style={{fontFamily: THEME.displayFont}}>
              Fake {meta.shortName}
            </h2>
          </div>
          <div className="flex items-center gap-2 shrink-0">
            <span className="text-xs font-extrabold text-[#4A5568] [@media(max-height:450px)]:hidden">
              {coveragePct}%
            </span>
            <span
              className={`px-2.5 py-0.5 rounded-full text-sm font-black border-2 border-[#1D2233] ${
                timeLeft <= 5 ? 'bg-[#E63946] text-white animate-pulse' : 'bg-[#F5B82E] text-[#1D2233]'
              }`}
              style={{fontFamily: THEME.displayFont}}>
              {timeLeft}s
            </span>
          </div>
        </div>

        {/* Drawing Canvas */}
        <div
          className="relative rounded-xl border-[3px] border-[#1D2233] bg-white overflow-hidden shadow-inner touch-none w-auto max-w-full"
          style={{aspectRatio: `${cw} / ${ch}`}}>
          <canvas
            ref={canvasRef}
            width={cw}
            height={ch}
            style={{
              width: `min(100%, calc(190px * ${cw} / ${ch}))`,
              aspectRatio: `${cw} / ${ch}`,
            }}
            className="h-auto block cursor-crosshair touch-none [@media(max-height:450px)]:!w-[192px]"
            onPointerDown={handlePointerDown}
            onPointerMove={handlePointerMove}
            onPointerUp={endDraw}
            onPointerCancel={endDraw}
          />
          <div className="absolute bottom-1.5 right-2 pointer-events-none text-[10px] font-bold text-[#948A78]">
            {activeStamp ? 'Tap to stamp!' : 'Drag to sketch fake!'}
          </div>
        </div>

        {/* Compact Toolbar */}
        <div className="w-full flex flex-wrap items-center justify-center gap-1.5">
          {DRAW_SWATCHES.map((sw) => {
            const active = !isEraser && !activeStamp && color === sw.color;
            return (
              <button
                key={sw.id}
                type="button"
                aria-label={sw.label}
                onClick={() => {
                  setColor(sw.color);
                  setIsEraser(false);
                  setActiveStamp(null);
                  gameAudio.playCrispClick();
                }}
                className={`w-8 h-8 [@media(max-height:450px)]:w-7 [@media(max-height:450px)]:h-7 rounded-full border-2 border-[#1D2233] transition-transform ${
                  active ? 'scale-110 ring-2 ring-[#1D2233] ring-offset-1' : ''
                }`}
                style={{backgroundColor: sw.color}}
              />
            );
          })}

          <div className="w-px h-6 bg-[#D8CEBC] mx-0.5" />

          {DRAW_STAMPS.map((st) => {
            const selected = activeStamp === st.id;
            return (
              <button
                key={st.id}
                type="button"
                title={st.name}
                onClick={() => {
                  setActiveStamp(selected ? null : st.id);
                  setIsEraser(false);
                  gameAudio.playCrispClick();
                }}
                className={`w-8 h-8 [@media(max-height:450px)]:w-7 [@media(max-height:450px)]:h-7 rounded-lg border-2 border-[#1D2233] text-sm font-black flex items-center justify-center ${
                  selected ? 'bg-[#F5B82E]' : 'bg-white'
                }`}>
                {st.label}
              </button>
            );
          })}

          <div className="w-px h-6 bg-[#D8CEBC] mx-0.5" />

          <button
            type="button"
            onClick={() => {
              setBrushSize((s) => (s === 8 ? 16 : s === 16 ? 24 : 8));
              gameAudio.playCrispClick();
            }}
            className="h-8 [@media(max-height:450px)]:h-7 px-2 rounded-lg border-2 border-[#1D2233] bg-white text-xs font-extrabold">
            {brushSize === 8 ? 'S' : brushSize === 16 ? 'M' : 'L'}
          </button>

          <button
            type="button"
            aria-label="Eraser"
            onClick={() => {
              setIsEraser((v) => !v);
              setActiveStamp(null);
              gameAudio.playCrispClick();
            }}
            className={`w-8 h-8 [@media(max-height:450px)]:w-7 [@media(max-height:450px)]:h-7 rounded-lg border-2 border-[#1D2233] flex items-center justify-center ${
              isEraser ? 'bg-[#F26444] text-white' : 'bg-white text-[#1D2233]'
            }`}>
            <Eraser size={15} />
          </button>

          <button
            type="button"
            aria-label="Clear"
            onClick={clearCanvas}
            className="w-8 h-8 [@media(max-height:450px)]:w-7 [@media(max-height:450px)]:h-7 rounded-lg border-2 border-[#1D2233] bg-white text-[#1D2233] flex items-center justify-center">
            <Trash2 size={15} />
          </button>
        </div>

        {/* Done Button */}
        <button
          type="button"
          onClick={finalize}
          data-testid="done-sketch-button"
          className="w-full min-h-[44px] rounded-xl border-[3px] border-[#1D2233] bg-[#22C55E] hover:bg-[#16A34A] text-white font-black text-base shadow-[0_4px_0_#1D2233] active:translate-y-0.5 flex items-center justify-center gap-2"
          style={{fontFamily: THEME.displayFont}}>
          <Check size={20} strokeWidth={3} />
          DONE! BAG THE FAKE
        </button>
      </div>
    </MenuOverlay>
  );
}

/**
 * Security Office Jailbreak: 10-second rotating-ring lockpick timing check.
 */
export function JailbreakModal({
  escapesLeft,
  onResult,
}: {
  escapesLeft: number;
  onResult: (escaped: boolean) => void;
}) {
  const totalTime = getConfig('jailbreakSeconds');
  const requiredLocks = getConfig('jailbreakLocksRequired');

  const [hits, setHits] = useState(0);
  const [timeLeft, setTimeLeft] = useState(totalTime);
  const [feedback, setFeedback] = useState<'none' | 'hit' | 'miss'>('none');
  const angleRef = useRef(0);
  const zoneStartRef = useRef(1.1);
  const zoneSizeRef = useRef(1.05);
  const needleRef = useRef<SVGLineElement>(null);
  const arcRef = useRef<SVGPathElement>(null);
  const hitsRef = useRef(0);
  const doneRef = useRef(false);

  const finish = useCallback(
    (ok: boolean) => {
      if (doneRef.current) return;
      doneRef.current = true;
      onResult(ok);
    },
    [onResult],
  );

  // Animate rotating needle smoothly at 60Hz via direct SVG mutation
  useEffect(() => {
    let raf = 0;
    let last = performance.now();
    const updateArc = () => {
      if (!arcRef.current) return;
      const a0 = zoneStartRef.current;
      const a1 = a0 + zoneSizeRef.current;
      const r = 68;
      const x0 = 90 + Math.cos(a0) * r;
      const y0 = 90 + Math.sin(a0) * r;
      const x1 = 90 + Math.cos(a1) * r;
      const y1 = 90 + Math.sin(a1) * r;
      const large = zoneSizeRef.current > Math.PI ? 1 : 0;
      arcRef.current.setAttribute(
        'd',
        `M ${x0} ${y0} A ${r} ${r} 0 ${large} 1 ${x1} ${y1}`,
      );
    };
    updateArc();

    const tick = (now: number) => {
      const dt = Math.min(0.05, (now - last) / 1000);
      last = now;
      const speed = 2.65 + hitsRef.current * 0.45;
      angleRef.current = (angleRef.current + speed * dt) % (Math.PI * 2);
      if (needleRef.current) {
        const nx = 90 + Math.cos(angleRef.current) * 76;
        const ny = 90 + Math.sin(angleRef.current) * 76;
        needleRef.current.setAttribute('x2', String(nx));
        needleRef.current.setAttribute('y2', String(ny));
      }
      updateArc();
      raf = requestAnimationFrame(tick);
    };
    raf = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(raf);
  }, []);

  // Countdown timer
  useEffect(() => {
    const id = window.setInterval(() => {
      setTimeLeft((prev) => {
        if (prev <= 1) {
          window.clearInterval(id);
          window.setTimeout(() => finish(false), 0);
          return 0;
        }
        return prev - 1;
      });
    }, 1000);
    return () => window.clearInterval(id);
  }, [finish]);

  const attemptLatch = useCallback(() => {
    if (doneRef.current) return;
    const a = angleRef.current;
    const z0 = zoneStartRef.current;
    const z1 = (z0 + zoneSizeRef.current) % (Math.PI * 2);
    const inZone =
      z0 <= z1 ? a >= z0 - 0.1 && a <= z1 + 0.1 : a >= z0 - 0.1 || a <= z1 + 0.1;

    if (inZone) {
      gameAudio.playCoinPickup();
      hitsRef.current += 1;
      setHits(hitsRef.current);
      setFeedback('hit');
      zoneStartRef.current = Math.random() * Math.PI * 2;
      zoneSizeRef.current = Math.max(0.75, zoneSizeRef.current - 0.1);
      if (hitsRef.current >= requiredLocks) {
        gameAudio.playPowerupChime();
        window.setTimeout(() => finish(true), 120);
      }
    } else {
      gameAudio.playErrorBuzz();
      setFeedback('miss');
      setTimeLeft((t) => Math.max(1, t - 1));
    }
    window.setTimeout(() => setFeedback('none'), 220);
  }, [finish, requiredLocks]);

  // Keyboard Space/E support
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.repeat) return;
      if (e.key === ' ' || e.code === 'Space' || e.key === 'e' || e.key === 'E' || e.key === 'Enter') {
        e.preventDefault();
        attemptLatch();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [attemptLatch]);

  return (
    <MenuOverlay tone="danger" zIndex={50} backdropClassName="bg-[#1D2233]/85">
      <div
        className="w-full max-w-sm max-h-[calc(100dvh-16px)] overflow-y-auto flex flex-col items-center rounded-2xl border-[4px] border-[#1D2233] bg-[#FFFBF2] shadow-[0_8px_0_#1D2233] p-5 [@media(max-height:450px)]:p-3 gap-3 [@media(max-height:450px)]:gap-1.5 text-[#1D2233]"
        style={{fontFamily: THEME.bodyFont}}>
        <div className="w-full flex items-center justify-between">
          <span
            className="px-2.5 py-0.5 rounded-full bg-[#E63946] text-white text-xs font-black border-2 border-[#1D2233]"
            style={{fontFamily: THEME.displayFont}}>
            SECURITY OFFICE!
          </span>
          <span
            className="px-2.5 py-0.5 rounded-full bg-[#F5B82E] text-[#1D2233] text-sm font-black border-2 border-[#1D2233]"
            style={{fontFamily: THEME.displayFont}}>
            {timeLeft}s
          </span>
        </div>

        <h2
          className="text-xl [@media(max-height:450px)]:text-lg font-black text-center"
          style={{fontFamily: THEME.displayFont}}>
          Pop the Vent Latch!
        </h2>

        <svg
          viewBox="0 0 180 180"
          className={`w-40 h-40 [@media(max-height:450px)]:w-28 [@media(max-height:450px)]:h-28 transition-transform ${
            feedback === 'hit' ? 'scale-105' : feedback === 'miss' ? 'scale-95' : ''
          }`}>
          <circle
            cx="90"
            cy="90"
            r="68"
            fill="#EFE7D6"
            stroke="#1D2233"
            strokeWidth="12"
          />
          <circle
            cx="90"
            cy="90"
            r="68"
            fill="none"
            stroke="#D8CEBC"
            strokeWidth="6"
          />
          <path
            ref={arcRef}
            fill="none"
            stroke="#22C55E"
            strokeWidth="16"
            strokeLinecap="round"
          />
          <line
            ref={needleRef}
            x1="90"
            y1="90"
            x2="166"
            y2="90"
            stroke="#F26444"
            strokeWidth="7"
            strokeLinecap="round"
          />
          <circle cx="90" cy="90" r="11" fill="#1D2233" />
          <text
            x="90"
            y="128"
            textAnchor="middle"
            fill="#1D2233"
            fontSize="16"
            fontWeight="900">
            {hits} / {requiredLocks}
          </text>
        </svg>

        <button
          type="button"
          onClick={attemptLatch}
          className="w-full min-h-[48px] rounded-xl border-[3px] border-[#1D2233] bg-[#F26444] hover:bg-[#C94429] text-white font-black text-lg shadow-[0_4px_0_#1D2233] active:translate-y-0.5"
          style={{fontFamily: THEME.displayFont}}>
          POP LATCH! (SPACE / TAP)
        </button>

        <p className="text-[11px] font-bold text-[#4A5568] text-center">
          Escapes remaining after this: {Math.max(0, escapesLeft - 1)}
        </p>
      </div>
    </MenuOverlay>
  );
}

/**
 * Diegetic magnifying-glass Inspection Pop-up when a Mall Officer examines a player-drawn fake.
 */
export function InspectionPopup({
  art,
  reactionText,
  isCaptain,
}: {
  art: ForgeryArtwork;
  reactionText: string;
  isCaptain: boolean;
}) {
  return (
    <div className="pointer-events-none fixed left-3 top-[64px] z-20 flex items-center gap-2.5 rounded-2xl border-[3px] border-[#1D2233] bg-[#FFFBF2]/95 px-3 py-2 shadow-[0_5px_0_#1D2233] max-w-[235px] animate-bounce">
      <div className="w-12 h-12 rounded-xl border-2 border-[#1D2233] bg-white flex items-center justify-center shrink-0 overflow-hidden">
        {art.dataUrl ? (
          <img
            src={art.dataUrl}
            alt={art.title}
            className="w-11 h-11 object-contain"
          />
        ) : (
          <Sparkles size={20} className="text-[#F5B82E]" />
        )}
      </div>
      <div className="min-w-0">
        <div
          className="text-[10px] font-black uppercase tracking-wide text-[#E63946]"
          style={{fontFamily: THEME.displayFont}}>
          {isCaptain ? 'Captain Inspects!' : 'Cop Inspects!'}
        </div>
        <div className="text-xs font-black text-[#1D2233] truncate">
          &ldquo;{art.title}&rdquo;
        </div>
        <div className="text-[11px] font-bold text-[#4A5568] truncate">
          {reactionText}
        </div>
      </div>
    </div>
  );
}

/**
 * End-of-Run Comedy Gallery Card showing all 3 player-drawn fakes.
 */
export function EndGalleryOverlay({
  won,
  score,
  bestScore,
  reason,
  ghostBonus,
  speedBonus,
  cloutBonus,
  forgeries,
  onPrimary,
  primaryLabel,
}: {
  won: boolean;
  score: number;
  bestScore: number;
  reason: string;
  ghostBonus: number;
  speedBonus: number;
  cloutBonus: number;
  forgeries: Partial<Record<TargetItemId, ForgeryArtwork>>;
  onPrimary: () => void;
  primaryLabel: string;
}) {
  return (
    <MenuOverlay
      tone={won ? 'victory' : 'danger'}
      zIndex={45}
      backdropClassName={won ? 'bg-[#0E6B62]/85' : 'bg-[#6B1D2A]/85'}>
      <div
        className="w-full max-w-md max-h-[calc(100dvh-16px)] overflow-y-auto flex flex-col items-center rounded-2xl border-[4px] border-[#1D2233] bg-[#FFFBF2] shadow-[0_8px_0_#1D2233] p-5 [@media(max-height:450px)]:p-3 gap-3 [@media(max-height:450px)]:gap-1.5 text-[#1D2233]"
        style={{fontFamily: THEME.bodyFont}}>
        <div className="flex flex-col items-center text-center">
          <span
            className={`px-3 py-0.5 rounded-full text-xs font-black text-white border-2 border-[#1D2233] ${
              won ? 'bg-[#22C55E]' : 'bg-[#E63946]'
            }`}
            style={{fontFamily: THEME.displayFont}}>
            {won ? 'GRAND HEIST CLEARED!' : 'MALL SECURITY WINS'}
          </span>
          <h1
            className="text-3xl sm:text-4xl [@media(max-height:450px)]:text-2xl font-black leading-tight text-[#1D2233]"
            style={{fontFamily: THEME.displayFont}}>
            {won ? 'Clean Getaway!' : 'Busted!'}
          </h1>
          <p className="text-xs font-bold text-[#4A5568]">{reason}</p>
        </div>

        {/* Score Row */}
        <div className="w-full grid grid-cols-2 gap-2 text-center">
          <div className="rounded-xl border-2 border-[#1D2233] bg-[#FEF5DC] py-1.5 px-2">
            <div className="text-[10px] font-extrabold text-[#946B17] uppercase">
              Prestige Score
            </div>
            <div
              className="text-xl [@media(max-height:450px)]:text-lg font-black"
              style={{fontFamily: THEME.displayFont}}>
              {score.toLocaleString()}
            </div>
          </div>
          <div className="rounded-xl border-2 border-[#1D2233] bg-[#DFF7F3] py-1.5 px-2">
            <div className="text-[10px] font-extrabold text-[#0E6B62] uppercase">
              Best Score
            </div>
            <div
              className="text-xl [@media(max-height:450px)]:text-lg font-black"
              style={{fontFamily: THEME.displayFont}}>
              {bestScore.toLocaleString()}
            </div>
          </div>
        </div>

        {won && (
          <div className="w-full flex flex-wrap justify-center gap-1.5 text-[11px] font-extrabold [@media(max-height:450px)]:hidden">
            <span className="px-2 py-0.5 rounded-full bg-[#E4EAF4] border border-[#1D2233]">
              Ghost +{ghostBonus}
            </span>
            <span className="px-2 py-0.5 rounded-full bg-[#DFF7F3] border border-[#1D2233]">
              Speed +{speedBonus}
            </span>
            <span className="px-2 py-0.5 rounded-full bg-[#F9E3F2] border border-[#1D2233]">
              Comedy +{cloutBonus}
            </span>
          </div>
        )}

        {/* Forgery Gallery */}
        <div className="w-full grid grid-cols-3 gap-2 [@media(max-height:450px)]:hidden">
          {TARGET_ITEMS.map((item) => {
            const art = forgeries[item.id];
            return (
              <div
                key={item.id}
                className="flex flex-col items-center rounded-xl border-2 border-[#1D2233] p-1.5 text-center"
                style={{backgroundColor: item.tintBg}}>
                <div className="w-full aspect-[4/3] rounded-lg border border-[#1D2233] bg-white flex items-center justify-center overflow-hidden">
                  {art?.dataUrl ? (
                    <img
                      src={art.dataUrl}
                      alt={art.title}
                      className="w-full h-full object-contain p-0.5"
                    />
                  ) : (
                    <span className="text-[10px] font-black text-[#948A78]">
                      UNSWAPPED
                    </span>
                  )}
                </div>
                <span className="text-[10px] font-black text-[#1D2233] truncate w-full mt-1">
                  {art ? art.title : item.shortName}
                </span>
              </div>
            );
          })}
        </div>

        <button
          type="button"
          autoFocus
          onClick={onPrimary}
          data-testid="start-button"
          className={`w-full min-h-[48px] rounded-xl border-[3px] border-[#1D2233] text-white font-black text-lg shadow-[0_4px_0_#1D2233] active:translate-y-0.5 flex items-center justify-center gap-2 ${
            won ? 'bg-[#18A999] hover:bg-[#0E6B62]' : 'bg-[#F26444] hover:bg-[#C94429]'
          }`}
          style={{fontFamily: THEME.displayFont}}>
          <RotateCw size={20} />
          {primaryLabel}
        </button>
      </div>
    </MenuOverlay>
  );
}
