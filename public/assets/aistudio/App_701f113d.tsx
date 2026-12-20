// tslint:disable
/* eslint-disable */
import {
  Check,
  HelpCircle,
  Menu,
  Play,
  RotateCw,
  ShieldAlert,
  Sparkles,
  Volume2,
  VolumeX,
  X,
} from 'lucide-react';
import React, {useCallback, useEffect, useRef, useState} from 'react';
import {
  BACKGROUND_MUSIC_URL,
  getConfig,
  HIGH_SCORE_STORAGE_KEY,
  TARGET_ITEMS,
  TargetItemId,
  THEME,
} from './constants';
import {
  buildMallWorld,
  createMallFloorCanvas,
  FloorId,
  FloorLayout,
  getDoorwayAwareGoal,
  getRoomAt,
  getTargetRoomRoofAlpha,
  hasLineOfSight,
  MallWorldLayout,
  resolveWorldCollisions,
  ShopperActivity,
  traceVisionConePoints,
} from './mallWorld';
import {
  EndGalleryOverlay,
  ForgeryArtwork,
  ForgeryModal,
  InspectionPopup,
  JailbreakModal,
} from './Overlays';
import {
  ASSETS_MANIFEST,
  createSpriteRenderers,
  GameSpriteRenderers,
} from './spriteManifest';
import {Dir8, SpriteAnimationState, SpriteRenderer} from './SpriteRenderer';
import {
  approach,
  createTouchState,
  FloatingStick,
  shapeStick,
  TapButton,
  useTouchMode,
  useTouchReset,
} from './TouchControls';
import BackgroundMusic from './utils/BackgroundMusic';
import {
  createFixedStepper,
  drawAsset,
  formatTime,
  gameAudio,
  GameState,
  MenuOverlay,
  prepareCanvas,
  useAssets,
  usePageVisibility,
} from './utils/helper';
import {
  usePlayground,
  usePlaygroundGameLifecycle,
  usePlaygroundResume,
  useRpc,
} from './utils/usePlayground';

interface CustomWindow extends Window {
  canHandleBackKey?: boolean;
}

type CopState = 'UNAWARE' | 'SUSPICIOUS' | 'SEARCHING' | 'ALERT';
type PlayerBlendMode =
  | 'stroll'
  | 'browse'
  | 'coffee'
  | 'admire'
  | 'phone'
  | 'selfie'
  | 'waiting';

interface PlayerSim {
  floor: FloorId;
  x: number;
  y: number;
  vx: number;
  vy: number;
  dir: Dir8;
  dirHoldTimer: number;
  gaitPhase: number;
  anim: SpriteAnimationState;
  blended: boolean;
  blendMode: PlayerBlendMode;
  blendQuality: number; // 0..1 (1 = perfectly camouflaged)
  shiftBlended: boolean;
  stairCooldown: number;
  immunityTimer: number;
  squash: number;
  stepTimer: number;
  carriedFake: ForgeryArtwork | null;
  decoyCooldown: number;
  bagColor: string;
}

interface ShopperSim {
  id: number;
  floor: FloorId;
  archetype: 'trendy' | 'casual' | 'posh';
  scale: number;
  pace: number;
  bagColor: string | null;
  x: number;
  y: number;
  vx: number;
  vy: number;
  dir: Dir8;
  dirHoldTimer: number;
  gaitPhase: number;
  anim: SpriteAnimationState;
  activity: ShopperActivity;
  stateTimer: number;
  targetX: number;
  targetY: number;
  targetFloor: FloorId;
  stairCooldown: number;
  panicTimer: number;
  selfieFlashTimer: number;
  selfieCooldown: number;
}

interface CopSim {
  id: string;
  floor: FloorId;
  homeFloor: FloorId;
  isCaptain: boolean;
  x: number;
  y: number;
  vx: number;
  vy: number;
  facingAngle: number;
  dir: Dir8;
  dirHoldTimer: number;
  anim: SpriteAnimationState;
  state: CopState;
  awareness: number; // 0..1
  routeIndex: number;
  waypointIndex: number;
  pauseTimer: number;
  searchTimer: number;
  lkpX: number;
  lkpY: number;
  lkpFloor: FloorId;
  stairCooldown: number;
  floorRoamTimer: number;
  inspectingCaseId: TargetItemId | null;
  inspectTimer: number;
  wrongArrestCooldown: number;
  lastKnownCaseFake: Set<TargetItemId>;
}

interface SoundRipple {
  floor: FloorId;
  x: number;
  y: number;
  r: number;
  maxR: number;
  color: string;
  alpha: number;
}

interface DecoyBall {
  floor: FloorId;
  x: number;
  y: number;
  vx: number;
  vy: number;
  life: number;
  pulseTimer: number;
}

interface Particle {
  floor: FloorId;
  x: number;
  y: number;
  vx: number;
  vy: number;
  life: number;
  maxLife: number;
  size: number;
  color: string;
  text?: string;
}

interface InspectionState {
  art: ForgeryArtwork;
  reactionText: string;
  isCaptain: boolean;
  timer: number;
}

interface FloorTransitionState {
  timer: number; // 0..duration
  duration: number;
  targetFloor: FloorId;
  targetX: number;
  targetY: number;
  switched: boolean;
  badgeTimer: number;
  badgeText: string;
}

interface HudSnapshot {
  floor: FloorId;
  roomLabel: string;
  timer: number;
  score: number;
  strikes: number;
  maxStrikes: number;
  swappedIds: TargetItemId[];
  carriedItemId: TargetItemId | null;
  blended: boolean;
  blendMode: PlayerBlendMode;
  blendQuality: number;
  decoyReady: boolean;
  alertActive: boolean;
  contextHint: string | null;
  escapesUsed: number;
}

const BLEND_MODE_LABEL: Record<PlayerBlendMode, string> = {
  stroll: 'STROLLING',
  browse: 'BROWSING',
  coffee: 'COFFEE',
  admire: 'ADMIRING',
  phone: 'PHONE',
  selfie: 'SELFIE',
  waiting: 'WAITING',
};

const BAG_PALETTE = [
  '#F26444',
  '#18A999',
  '#F5B82E',
  '#B8338A',
  '#3B82F6',
  '#EC4899',
  '#8B5CF6',
  '#10B981',
];

function readBestScore(): number {
  try {
    const raw = window.localStorage.getItem(HIGH_SCORE_STORAGE_KEY);
    const n = raw ? parseInt(raw, 10) : 0;
    return Number.isFinite(n) && n > 0 ? n : 0;
  } catch {
    return 0;
  }
}

function writeBestScore(score: number): void {
  try {
    const prev = readBestScore();
    if (score > prev) {
      window.localStorage.setItem(HIGH_SCORE_STORAGE_KEY, String(score));
    }
  } catch {}
}

function normalizeAngle(a: number): number {
  let r = a % (Math.PI * 2);
  if (r > Math.PI) r -= Math.PI * 2;
  if (r < -Math.PI) r += Math.PI * 2;
  return r;
}

function createInitialShoppers(world: MallWorldLayout): ShopperSim[] {
  const total = getConfig('shopperCount');
  const archetypes: Array<'trendy' | 'casual' | 'posh'> = [
    'trendy',
    'casual',
    'posh',
  ];
  const list: ShopperSim[] = [];
  for (let i = 0; i < total; i++) {
    const floorId: FloorId = i < Math.ceil(total * 0.52) ? 0 : 1;
    const fl = world.floors[floorId];
    const pois = fl.shopperPOIs;
    const poi = pois[i % pois.length];
    const spread = 26 + Math.random() * 55;
    const pos = {
      x: poi.x + (Math.random() - 0.5) * spread * 2,
      y: poi.y + (Math.random() - 0.5) * spread * 2,
    };
    resolveWorldCollisions(pos, 18, fl);
    const hasBag = i % 3 !== 0;
    const arch = archetypes[i % archetypes.length];
    const initialAct: ShopperActivity =
      poi.activity === 'stairs' ? 'stroll' : poi.activity;
    list.push({
      id: i,
      floor: floorId,
      archetype: arch,
      scale: 0.9 + ((i * 37) % 19) * 0.01, // Natural height variety 0.90..1.08
      pace: 0.86 + ((i * 29) % 17) * 0.02, // Natural walking pace
      bagColor: hasBag ? BAG_PALETTE[i % BAG_PALETTE.length] : null,
      x: pos.x,
      y: pos.y,
      vx: 0,
      vy: 0,
      dir: poi.facingDir ?? 's',
      dirHoldTimer: 0,
      gaitPhase: Math.random() * Math.PI * 2,
      anim: {
        currentAction: 'idle',
        currentFrame: Math.floor(Math.random() * 16),
        timer: Math.random() * 0.2,
      },
      activity: initialAct,
      stateTimer: 1.5 + Math.random() * 5.5,
      targetX: pos.x,
      targetY: pos.y,
      targetFloor: floorId,
      stairCooldown: 2 + Math.random() * 4,
      panicTimer: 0,
      selfieFlashTimer: 0,
      selfieCooldown: 2 + Math.random() * 6,
    });
  }
  return list;
}

function createInitialCops(world: MallWorldLayout): CopSim[] {
  const cops: CopSim[] = [];
  // 1F: 2 Patrol Officers + 1 Captain
  const f1 = world.floors[0];
  for (let i = 0; i < 3; i++) {
    const route = f1.patrolRoutes[i % f1.patrolRoutes.length];
    const start = route[0];
    cops.push({
      id: `f1_cop_${i}`,
      floor: 0,
      homeFloor: 0,
      isCaptain: false,
      x: start.x,
      y: start.y,
      vx: 0,
      vy: 0,
      facingAngle: Math.PI / 2,
      dir: 's',
      dirHoldTimer: 0,
      anim: {currentAction: 'idle', currentFrame: i * 4, timer: 0},
      state: 'UNAWARE',
      awareness: 0,
      routeIndex: i,
      waypointIndex: 1 % route.length,
      pauseTimer: 0,
      searchTimer: 0,
      lkpX: start.x,
      lkpY: start.y,
      lkpFloor: 0,
      stairCooldown: 4,
      floorRoamTimer: 22 + i * 9,
      inspectingCaseId: null,
      inspectTimer: 0,
      wrongArrestCooldown: 0,
      lastKnownCaseFake: new Set(),
    });
  }
  // 2F: 2 Patrol Officers + 1 Senior Captain
  const f2 = world.floors[1];
  for (let i = 0; i < 2; i++) {
    const route = f2.patrolRoutes[i % f2.patrolRoutes.length];
    const start = route[0];
    cops.push({
      id: `f2_cop_${i}`,
      floor: 1,
      homeFloor: 1,
      isCaptain: false,
      x: start.x,
      y: start.y,
      vx: 0,
      vy: 0,
      facingAngle: Math.PI / 2,
      dir: 's',
      dirHoldTimer: 0,
      anim: {currentAction: 'idle', currentFrame: i * 5, timer: 0},
      state: 'UNAWARE',
      awareness: 0,
      routeIndex: i,
      waypointIndex: 1 % route.length,
      pauseTimer: 0,
      searchTimer: 0,
      lkpX: start.x,
      lkpY: start.y,
      lkpFloor: 1,
      stairCooldown: 4,
      floorRoamTimer: 28 + i * 11,
      inspectingCaseId: null,
      inspectTimer: 0,
      wrongArrestCooldown: 0,
      lastKnownCaseFake: new Set(),
    });
  }
  const capRoute = f2.patrolRoutes[2];
  const capStart = capRoute[0];
  cops.push({
    id: 'captain',
    floor: 1,
    homeFloor: 1,
    isCaptain: true,
    x: capStart.x,
    y: capStart.y,
    vx: 0,
    vy: 0,
    facingAngle: 0,
    dir: 'e',
    dirHoldTimer: 0,
    anim: {currentAction: 'idle', currentFrame: 2, timer: 0},
    state: 'UNAWARE',
    awareness: 0,
    routeIndex: 2,
    waypointIndex: 1 % capRoute.length,
    pauseTimer: 0,
    searchTimer: 0,
    lkpX: capStart.x,
    lkpY: capStart.y,
    lkpFloor: 1,
    stairCooldown: 4,
    floorRoamTimer: 24,
    inspectingCaseId: null,
    inspectTimer: 0,
    wrongArrestCooldown: 0,
    lastKnownCaseFake: new Set(),
  });
  return cops;
}

/** Tiny procedural prop helper: swinging shopping tote bag */
function drawShoppingBagProp(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  color: string,
  swingAngle: number,
  scale = 1,
) {
  ctx.save();
  ctx.translate(x, y);
  ctx.rotate(swingAngle);
  ctx.scale(scale, scale);
  // Handle arch
  ctx.strokeStyle = '#1D2233';
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.arc(0, -10, 4, Math.PI, 0, false);
  ctx.stroke();
  // Bag body
  ctx.fillStyle = color;
  ctx.strokeStyle = '#1D2233';
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.roundRect(-6.5, -10, 13, 15, 2.5);
  ctx.fill();
  ctx.stroke();
  // Subtle highlight fold
  ctx.fillStyle = 'rgba(255,255,255,0.28)';
  ctx.fillRect(-4, -8, 3, 11);
  ctx.restore();
}

/** Tiny procedural prop helper: glowing smartphone */
function drawPhoneProp(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  tNow: number,
  isSelfie = false,
) {
  ctx.save();
  ctx.translate(x, y);
  ctx.rotate(isSelfie ? -0.35 : 0.2);
  ctx.fillStyle = '#1D2233';
  ctx.beginPath();
  ctx.roundRect(-4.5, -8, 9, 14, 2);
  ctx.fill();
  ctx.fillStyle = isSelfie ? '#FDE68A' : '#7DD3FC';
  ctx.fillRect(-3, -6, 6, 10);
  if (!isSelfie) {
    // Soft tiny glow pulse
    ctx.globalAlpha = 0.25 + 0.15 * Math.sin(tNow * 6);
    ctx.fillStyle = '#38BDF8';
    ctx.beginPath();
    ctx.arc(0, -2, 8, 0, Math.PI * 2);
    ctx.fill();
  }
  ctx.restore();
}

/** Tiny procedural prop helper: warm coffee cup with steam */
function drawCoffeeCupProp(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  tNow: number,
) {
  ctx.save();
  ctx.translate(x, y);
  // Cup body
  ctx.fillStyle = '#FFFBF2';
  ctx.strokeStyle = '#1D2233';
  ctx.lineWidth = 1.8;
  ctx.beginPath();
  ctx.roundRect(-4.5, -7, 9, 11, 2);
  ctx.fill();
  ctx.stroke();
  // Kraft sleeve
  ctx.fillStyle = '#D97706';
  ctx.fillRect(-4.2, -3, 8.4, 4.5);
  // Lid
  ctx.fillStyle = '#334155';
  ctx.fillRect(-5.5, -9, 11, 2.5);
  // Soft steam wisp
  const sy = (tNow * 14) % 8;
  ctx.globalAlpha = Math.max(0, 0.55 - sy / 12);
  ctx.strokeStyle = '#FFFFFF';
  ctx.lineWidth = 1.5;
  ctx.beginPath();
  ctx.moveTo(-1.5, -10 - sy * 0.6);
  ctx.lineTo(1.5, -13 - sy * 0.9);
  ctx.stroke();
  ctx.restore();
}

/** Crisp compact floating activity bubble over shoppers / blended player */
function drawActivityBubble(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  kind: 'browse' | 'phone' | 'selfie' | 'coffee' | 'admire' | 'panic',
  tNow: number,
) {
  const bob = Math.sin(tNow * 4 + x * 0.1) * 1.5;
  ctx.save();
  ctx.translate(x, y + bob);
  // Rounded tiny badge
  ctx.fillStyle =
    kind === 'panic'
      ? '#FEE2E2'
      : kind === 'admire'
      ? '#FEF3C7'
      : kind === 'coffee'
      ? '#FFEDD5'
      : '#FFFFFF';
  ctx.strokeStyle = '#1D2233';
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.arc(0, 0, 10, 0, Math.PI * 2);
  ctx.fill();
  ctx.stroke();

  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.font = 'bold 11px sans-serif';
  if (kind === 'browse') {
    ctx.strokeStyle = '#0E6B62';
    ctx.lineWidth = 1.6;
    ctx.beginPath();
    ctx.moveTo(-4, 3);
    ctx.lineTo(0, -2);
    ctx.lineTo(4, 3);
    ctx.closePath();
    ctx.stroke();
    ctx.beginPath();
    ctx.arc(0, -4, 1.8, Math.PI, 0.2, false);
    ctx.stroke();
  } else if (kind === 'phone') {
    ctx.fillStyle = '#0284C7';
    ctx.fillRect(-3, -4.5, 6, 9);
    ctx.fillStyle = '#BAE6FD';
    ctx.fillRect(-2, -3, 4, 5.5);
  } else if (kind === 'selfie') {
    ctx.fillStyle = '#B8338A';
    ctx.beginPath();
    ctx.arc(0, 0, 3.2, 0, Math.PI * 2);
    ctx.fill();
    ctx.fillStyle = '#FDE68A';
    ctx.beginPath();
    ctx.arc(-4.5, -4, 1.8, 0, Math.PI * 2);
    ctx.fill();
  } else if (kind === 'coffee') {
    ctx.fillStyle = '#92400E';
    ctx.fillRect(-3.5, -2.5, 7, 6);
    ctx.fillStyle = '#FFFBF2';
    ctx.fillRect(-2.5, -1.5, 5, 1.6);
  } else if (kind === 'admire') {
    ctx.fillStyle = '#D97706';
    ctx.fillText('✦', 0, 1);
  } else {
    ctx.fillStyle = '#E63946';
    ctx.fillText('!', 0, 1);
  }
  ctx.restore();
}

export default function App() {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const stepperRef = useRef<ReturnType<typeof createFixedStepper>>();
  const canvasWidth = getConfig('baseCanvasWidth') as number;
  const canvasHeight = getConfig('baseCanvasHeight') as number;

  // --- Distinctive Google Fonts injection ---
  useEffect(() => {
    const id = 'bootleg-mall-fonts';
    if (document.getElementById(id)) return;
    const link = document.createElement('link');
    link.id = id;
    link.rel = 'stylesheet';
    link.href =
      'https://fonts.googleapis.com/css2?family=Fredoka:wght@500;600;700&family=Nunito:wght@700;800;900&display=swap';
    document.head.appendChild(link);
  }, []);

  // --- PLAYGROUND SDK INTEGRATION ---
  const {sdk, isReady} = usePlayground();
  const [exitChat] = useRpc<Record<string, unknown>, void>('ExitChat');

  // --- ASSETS ---
  const {assets, isReady: assetsReady} = useAssets(ASSETS_MANIFEST);
  const isPageVisible = usePageVisibility();

  // Do not remove: Playground save/resume
  const {initialLevel, initialScore, persistenceEnabled, autoStartPending} =
    usePlaygroundResume({
      isReady,
      assetsReady,
      onAutoStart: () => {
        if (gameStateRef.current.status === 'START') {
          initGame();
        }
      },
    });

  const startLevel = initialLevel;
  const startScore = initialScore;
  const levelStartScoreRef = useRef(startScore);
  const prevLevelRef = useRef(startLevel);
  const runWonRef = useRef(false);

  const [gameState, setGameState] = useState<GameState>({
    status: 'START',
    score: startScore,
    level: startLevel,
    timer: getConfig('timeLimit'),
  });
  const gameStateRef = useRef(gameState);
  gameStateRef.current = gameState;

  // --- Shared Menu / Overlay / Audio / Assist States ---
  const [isGameMenuOpen, setIsGameMenuOpen] = useState(false);
  const [isHowToPlayOpen, setIsHowToPlayOpen] = useState(false);
  const [sfxMuted, setSfxMuted] = useState(false);
  const [musicMuted, setMusicMuted] = useState(false);
  const [assistOn, setAssistOn] = useState(false);

  // --- Gameplay Modal States ---
  const [activeForgeryItem, setActiveForgeryItem] =
    useState<TargetItemId | null>(null);
  const [showJailbreak, setShowJailbreak] = useState(false);
  const [inspectionPopup, setInspectionPopup] =
    useState<InspectionState | null>(null);
  const [bestScore, setBestScore] = useState<number>(readBestScore);
  const [endDetails, setEndDetails] = useState<{
    reason: string;
    ghostBonus: number;
    speedBonus: number;
    cloutBonus: number;
    forgeries: Partial<Record<TargetItemId, ForgeryArtwork>>;
  }>({
    reason: '',
    ghostBonus: 0,
    speedBonus: 0,
    cloutBonus: 0,
    forgeries: {},
  });

  const [hud, setHud] = useState<HudSnapshot>({
    floor: 0,
    roomLabel: 'GRAND ATRIUM',
    timer: getConfig('timeLimit'),
    score: startScore,
    strikes: 0,
    maxStrikes: getConfig('maxStrikes'),
    swappedIds: [],
    carriedItemId: null,
    blended: false,
    blendMode: 'stroll',
    blendQuality: 0,
    decoyReady: true,
    alertActive: false,
    contextHint: null,
    escapesUsed: 0,
  });

  // --- Touch Controls (MUST be AFTER gameState & isGameMenuOpen) ---
  const touchRef = useRef(createTouchState());
  const showTouchControls = useTouchMode(touchRef);
  useTouchReset(touchRef, gameState.status, showTouchControls, isGameMenuOpen);

  // Sync Refs for 60 FPS loop
  const isGameMenuOpenRef = useRef(isGameMenuOpen);
  isGameMenuOpenRef.current = isGameMenuOpen;
  const isHowToPlayOpenRef = useRef(isHowToPlayOpen);
  isHowToPlayOpenRef.current = isHowToPlayOpen;
  const activeForgeryItemRef = useRef(activeForgeryItem);
  activeForgeryItemRef.current = activeForgeryItem;
  const showJailbreakRef = useRef(showJailbreak);
  showJailbreakRef.current = showJailbreak;
  const assistOnRef = useRef(assistOn);
  assistOnRef.current = assistOn;

  // --- World, Sprite Renderers & Offscreen Floor Buffers (1F & 2F) ---
  const worldRef = useRef<MallWorldLayout>(buildMallWorld());
  const renderersRef = useRef<GameSpriteRenderers | null>(null);
  if (!renderersRef.current) {
    renderersRef.current = createSpriteRenderers();
  }
  const floorCanvasesRef = useRef<
    [HTMLCanvasElement | null, HTMLCanvasElement | null]
  >([null, null]);
  useEffect(() => {
    floorCanvasesRef.current = [
      createMallFloorCanvas(worldRef.current.floors[0]),
      createMallFloorCanvas(worldRef.current.floors[1]),
    ];
  }, []);

  // Room fog-of-war alpha map (smooth cutaway fade!)
  const roomAlphasRef = useRef<Record<string, number>>({});

  // Floor transition fade & badge
  const floorTransRef = useRef<FloorTransitionState>({
    timer: 0,
    duration: 0.24,
    targetFloor: 0,
    targetX: 1000,
    targetY: 1065,
    switched: true,
    badgeTimer: 0,
    badgeText: '1F ATRIUM',
  });

  // --- High-Frequency Simulation Refs ---
  const playerRef = useRef<PlayerSim>({
    floor: 0,
    x: worldRef.current.playerSpawn.x,
    y: worldRef.current.playerSpawn.y,
    vx: 0,
    vy: 0,
    dir: 'n',
    dirHoldTimer: 0,
    gaitPhase: 0,
    anim: {currentAction: 'idle', currentFrame: 0, timer: 0},
    blended: false,
    blendMode: 'stroll',
    blendQuality: 0,
    shiftBlended: false,
    stairCooldown: 0,
    immunityTimer: 0,
    squash: 0,
    stepTimer: 0,
    carriedFake: null,
    decoyCooldown: 0,
    bagColor: '#18A999',
  });
  const shoppersRef = useRef<ShopperSim[]>(
    createInitialShoppers(worldRef.current),
  );
  const copsRef = useRef<CopSim[]>(createInitialCops(worldRef.current));
  const ripplesRef = useRef<SoundRipple[]>([]);
  const particlesRef = useRef<Particle[]>([]);
  const decoysRef = useRef<DecoyBall[]>([]);
  const swappedRef = useRef<Partial<Record<TargetItemId, ForgeryArtwork>>>({});
  const swappedImgsRef = useRef<Partial<Record<TargetItemId, HTMLImageElement>>>(
    {},
  );
  const timerRef = useRef<number>(getConfig('timeLimit'));
  const scoreRef = useRef<number>(startScore);
  const strikesRef = useRef<number>(0);
  const escapesUsedRef = useRef<number>(0);
  const everAlertedRef = useRef<boolean>(false);
  const shakeTimerRef = useRef<number>(0);
  const hitstopTimerRef = useRef<number>(0);
  const camRef = useRef<{x: number; y: number}>({
    x: worldRef.current.playerSpawn.x - canvasWidth / 2,
    y: worldRef.current.playerSpawn.y - canvasHeight / 2,
  });
  const animTimeRef = useRef<number>(0);
  const hudSyncTimerRef = useRef<number>(0);
  const inspectionRef = useRef<InspectionState | null>(null);
  const propAnimsRef = useRef<{
    fountain: SpriteAnimationState;
    booth: SpriteAnimationState;
    caseAnim: SpriteAnimationState;
    gate: SpriteAnimationState;
    sneaker: SpriteAnimationState;
    handbag: SpriteAnimationState;
    watch: SpriteAnimationState;
  }>({
    fountain: {currentAction: 'other', currentFrame: 0, timer: 0},
    booth: {currentAction: 'other', currentFrame: 0, timer: 0},
    caseAnim: {currentAction: 'other', currentFrame: 0, timer: 0},
    gate: {currentAction: 'other', currentFrame: 0, timer: 0},
    sneaker: {currentAction: 'other', currentFrame: 0, timer: 0},
    handbag: {currentAction: 'other', currentFrame: 0, timer: 0},
    watch: {currentAction: 'other', currentFrame: 0, timer: 0},
  });

  // Extra keyboard tracking (Shift, B, E, Space, Escape)
  const keysRef = useRef<{
    shift: boolean;
    blendTogglePressed: boolean;
    actionPressed: boolean;
  }>({
    shift: false,
    blendTogglePressed: false,
    actionPressed: false,
  });
  const prevShiftHeldRef = useRef<boolean>(false);

  // Sync playground level start score
  useEffect(() => {
    if (gameState.level !== prevLevelRef.current) {
      prevLevelRef.current = gameState.level;
      levelStartScoreRef.current = gameStateRef.current.score;
    }
  }, [gameState.level]);

  useEffect(() => {
    if (gameState.status === 'VICTORY') {
      runWonRef.current = true;
      gameAudio.playVictoryFanfare();
    } else if (gameState.status === 'GAME_OVER') {
      gameAudio.playDefeatMotif();
    }
  }, [gameState.status]);

  useEffect(() => {
    const canHandleBackKey = gameState.status !== 'START';
    (window as CustomWindow).canHandleBackKey = canHandleBackKey;
    if (window.parent && window.parent !== window) {
      window.parent.postMessage(
        {
          type: 'PLAYGROUND_CAN_HANDLE_BACK_KEY',
          value: canHandleBackKey,
        },
        '*',
      );
    }
  }, [gameState.status]);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Shift') keysRef.current.shift = true;
      if (e.key === 'b' || e.key === 'B') {
        if (!e.repeat) keysRef.current.blendTogglePressed = true;
      }
      if (
        e.key === 'e' ||
        e.key === 'E' ||
        e.key === ' ' ||
        e.code === 'Space'
      ) {
        if (
          !e.repeat &&
          gameStateRef.current.status === 'PLAYING' &&
          !isGameMenuOpenRef.current &&
          !isHowToPlayOpenRef.current &&
          !activeForgeryItemRef.current &&
          !showJailbreakRef.current
        ) {
          e.preventDefault();
          keysRef.current.actionPressed = true;
        }
      }
      if (e.key === 'Escape' || e.code === 'Escape') {
        if (e.repeat) return;
        if (isHowToPlayOpenRef.current) {
          setIsHowToPlayOpen(false);
          return;
        }
        if (gameStateRef.current.status === 'PLAYING') {
          if (activeForgeryItemRef.current || showJailbreakRef.current) {
            return;
          }
          setIsGameMenuOpen((prev) => !prev);
          gameAudio.playCrispClick();
        } else if (gameStateRef.current.status === 'START') {
          exitChat({}).catch(() => {});
        }
      }
    };
    const onKeyUp = (e: KeyboardEvent) => {
      if (e.key === 'Shift') keysRef.current.shift = false;
    };
    const onBlur = () => {
      keysRef.current.shift = false;
      keysRef.current.blendTogglePressed = false;
      keysRef.current.actionPressed = false;
    };
    window.addEventListener('keydown', onKeyDown);
    window.addEventListener('keyup', onKeyUp);
    window.addEventListener('blur', onBlur);
    return () => {
      window.removeEventListener('keydown', onKeyDown);
      window.removeEventListener('keyup', onKeyUp);
      window.removeEventListener('blur', onBlur);
    };
  }, [exitChat]);

  // Movement keys ref (WASD + Arrow keys)
  const moveKeysRef = useRef({
    left: false,
    right: false,
    up: false,
    down: false,
  });
  useEffect(() => {
    const mapKey = (k: string): 'left' | 'right' | 'up' | 'down' | null => {
      if (k === 'ArrowLeft' || k === 'a' || k === 'A' || k === 'KeyA')
        return 'left';
      if (k === 'ArrowRight' || k === 'd' || k === 'D' || k === 'KeyD')
        return 'right';
      if (k === 'ArrowUp' || k === 'w' || k === 'W' || k === 'KeyW') return 'up';
      if (k === 'ArrowDown' || k === 's' || k === 'S' || k === 'KeyS')
        return 'down';
      return null;
    };
    const onDown = (e: KeyboardEvent) => {
      const dir = mapKey(e.key) ?? mapKey(e.code);
      if (dir) {
        if (
          e.key.startsWith('Arrow') &&
          gameStateRef.current.status === 'PLAYING'
        ) {
          e.preventDefault();
        }
        moveKeysRef.current[dir] = true;
      }
    };
    const onUp = (e: KeyboardEvent) => {
      const dir = mapKey(e.key) ?? mapKey(e.code);
      if (dir) moveKeysRef.current[dir] = false;
    };
    const onBlur = () => {
      moveKeysRef.current = {left: false, right: false, up: false, down: false};
    };
    window.addEventListener('keydown', onDown);
    window.addEventListener('keyup', onUp);
    window.addEventListener('blur', onBlur);
    return () => {
      window.removeEventListener('keydown', onDown);
      window.removeEventListener('keyup', onUp);
      window.removeEventListener('blur', onBlur);
    };
  }, []);

  useEffect(() => {
    gameAudio.setVolume(getConfig('defaultSfxVolume'));
  }, []);

  const spawnBurst = useCallback(
    (
      floor: FloorId,
      x: number,
      y: number,
      color: string,
      count: number,
      text?: string,
    ) => {
      if (text) {
        particlesRef.current.push({
          floor,
          x,
          y: y - 16,
          vx: (Math.random() - 0.5) * 18,
          vy: -52,
          life: 1.2,
          maxLife: 1.2,
          size: 16,
          color,
          text,
        });
      }
      for (let i = 0; i < count; i++) {
        const ang = Math.random() * Math.PI * 2;
        const spd = 45 + Math.random() * 105;
        particlesRef.current.push({
          floor,
          x,
          y,
          vx: Math.cos(ang) * spd,
          vy: Math.sin(ang) * spd - 25,
          life: 0.45 + Math.random() * 0.35,
          maxLife: 0.8,
          size: 4 + Math.random() * 4.5,
          color,
        });
      }
    },
    [],
  );

  // --- Core Lifecycle ---
  const resetEntitiesForRun = useCallback((initialScoreVal: number) => {
    const world = worldRef.current;
    playerRef.current = {
      floor: world.playerSpawn.floor,
      x: world.playerSpawn.x,
      y: world.playerSpawn.y,
      vx: 0,
      vy: 0,
      dir: 'n',
      dirHoldTimer: 0,
      gaitPhase: 0,
      anim: {currentAction: 'idle', currentFrame: 0, timer: 0},
      blended: false,
      blendMode: 'stroll',
      blendQuality: 0,
      shiftBlended: false,
      stairCooldown: 0.5,
      immunityTimer: 0,
      squash: 0,
      stepTimer: 0,
      carriedFake: null,
      decoyCooldown: 0,
      bagColor: '#18A999',
    };
    shoppersRef.current = createInitialShoppers(world);
    copsRef.current = createInitialCops(world);
    ripplesRef.current = [];
    particlesRef.current = [];
    decoysRef.current = [];
    swappedRef.current = {};
    swappedImgsRef.current = {};
    roomAlphasRef.current = {};
    for (const fl of world.floors) {
      for (const rm of fl.rooms) {
        roomAlphasRef.current[rm.id] = 0.98;
      }
    }
    floorTransRef.current = {
      timer: 0,
      duration: 0.24,
      targetFloor: 0,
      targetX: world.playerSpawn.x,
      targetY: world.playerSpawn.y,
      switched: true,
      badgeTimer: 1.8,
      badgeText: '1F • GROUND ATRIUM',
    };
    timerRef.current = getConfig('timeLimit');
    scoreRef.current = initialScoreVal;
    strikesRef.current = 0;
    escapesUsedRef.current = 0;
    everAlertedRef.current = false;
    shakeTimerRef.current = 0;
    hitstopTimerRef.current = 0;
    inspectionRef.current = null;
    setInspectionPopup(null);
    setActiveForgeryItem(null);
    setShowJailbreak(false);
    setIsGameMenuOpen(false);
    setIsHowToPlayOpen(false);
    setHud({
      floor: 0,
      roomLabel: 'GRAND ATRIUM',
      timer: getConfig('timeLimit'),
      score: initialScoreVal,
      strikes: 0,
      maxStrikes: getConfig('maxStrikes'),
      swappedIds: [],
      carriedItemId: null,
      blended: false,
      blendMode: 'stroll',
      blendQuality: 0,
      decoyReady: true,
      alertActive: false,
      contextHint: null,
      escapesUsed: 0,
    });
  }, []);

  const startRun = useCallback(
    (level: number, score: number) => {
      levelStartScoreRef.current = score;
      prevLevelRef.current = level;
      runWonRef.current = false;
      resetEntitiesForRun(score);
      setGameState({
        status: 'PLAYING',
        level,
        score,
        timer: getConfig('timeLimit'),
      });
      if (sdk) {
        sdk.startGame();
      }
      gameAudio.playConfirmSelect();
    },
    [resetEntitiesForRun, sdk],
  );

  const initGame = useCallback(() => {
    if (persistenceEnabled && !runWonRef.current) {
      startRun(gameStateRef.current.level, levelStartScoreRef.current);
    } else {
      startRun(1, 0);
    }
  }, [startRun, persistenceEnabled]);

  const resetGame = useCallback(() => {
    startRun(1, 0);
  }, [startRun]);

  const quitToMenu = useCallback(() => {
    setIsGameMenuOpen(false);
    setIsHowToPlayOpen(false);
    setActiveForgeryItem(null);
    setShowJailbreak(false);
    setInspectionPopup(null);
    setGameState((prev) => ({...prev, status: 'START'}));
  }, []);

  const triggerGameOver = useCallback((reason: string) => {
    const finalScore = Math.round(scoreRef.current);
    writeBestScore(finalScore);
    setBestScore(readBestScore());
    setEndDetails({
      reason,
      ghostBonus: 0,
      speedBonus: 0,
      cloutBonus: 0,
      forgeries: {...swappedRef.current},
    });
    setActiveForgeryItem(null);
    setShowJailbreak(false);
    setGameState((prev) => ({
      ...prev,
      status: 'GAME_OVER',
      score: finalScore,
      timer: Math.max(0, Math.ceil(timerRef.current)),
    }));
  }, []);

  const triggerVictory = useCallback(() => {
    const ghostBonus = everAlertedRef.current ? 0 : 1200;
    const speedBonus = Math.round(Math.max(0, timerRef.current) * 12);
    const cloutBonus = Object.values(swappedRef.current).reduce(
      (sum, art) => sum + (art ? art.humorScore * 5 : 0),
      0,
    );
    const finalScore = Math.round(
      scoreRef.current + ghostBonus + speedBonus + cloutBonus,
    );
    scoreRef.current = finalScore;
    writeBestScore(finalScore);
    setBestScore(readBestScore());
    setEndDetails({
      reason: 'All 3 luxury knockoffs swapped & escaped!',
      ghostBonus,
      speedBonus,
      cloutBonus,
      forgeries: {...swappedRef.current},
    });
    setActiveForgeryItem(null);
    setShowJailbreak(false);
    gameAudio.playLevelUpStinger();
    setGameState((prev) => ({
      ...prev,
      status: 'VICTORY',
      score: finalScore,
      timer: Math.max(0, Math.ceil(timerRef.current)),
    }));
  }, []);

  const handleForgeryComplete = useCallback(
    (art: ForgeryArtwork) => {
      const p = playerRef.current;
      p.carriedFake = art;
      if (art.dataUrl) {
        const img = new Image();
        img.src = art.dataUrl;
        swappedImgsRef.current[art.itemId] = img;
      }
      spawnBurst(
        p.floor,
        p.x,
        p.y - 24,
        '#18A999',
        14,
        `SKETCHED: ${art.title}!`,
      );
      p.squash = 0.25;
      setActiveForgeryItem(null);
    },
    [spawnBurst],
  );

  const handleJailbreakResult = useCallback(
    (escaped: boolean) => {
      setShowJailbreak(false);
      if (escaped) {
        escapesUsedRef.current += 1;
        const p = playerRef.current;
        p.floor = worldRef.current.jailbreakRelease.floor;
        p.x = worldRef.current.jailbreakRelease.x;
        p.y = worldRef.current.jailbreakRelease.y;
        p.vx = 0;
        p.vy = 0;
        p.blended = false;
        p.shiftBlended = false;
        p.immunityTimer = getConfig('disguiseImmunitySeconds');
        p.squash = 0.3;
        p.stairCooldown = 0.8;
        camRef.current.x = Math.max(
          0,
          Math.min(worldRef.current.width - canvasWidth, p.x - canvasWidth / 2),
        );
        camRef.current.y = Math.max(
          0,
          Math.min(
            worldRef.current.height - canvasHeight,
            p.y - canvasHeight / 2,
          ),
        );
        for (const c of copsRef.current) {
          if (c.state === 'ALERT') {
            c.state = 'SEARCHING';
            c.awareness = 0.45;
            c.searchTimer = 2.6;
          }
        }
        spawnBurst(p.floor, p.x, p.y - 20, '#22C55E', 18, 'ESCAPED! DISGUISED');
        gameAudio.playPowerupChime();
      } else {
        triggerGameOver('Failed to escape the Security Office vent!');
      }
    },
    [canvasHeight, canvasWidth, spawnBurst, triggerGameOver],
  );

  usePlaygroundGameLifecycle(gameState, sdk);

  const hasAutoplayed = useRef(false);
  useEffect(() => {
    if (
      !hasAutoplayed.current &&
      new URLSearchParams(window.location.search).has('autoplay')
    ) {
      hasAutoplayed.current = true;
      initGame();
    }
  }, [initGame]);

  // --- Helper: find nearest shopper on same floor ---
  const findNearestShopper = (
    floor: FloorId,
    x: number,
    y: number,
    maxR: number,
  ): ShopperSim | null => {
    let best: ShopperSim | null = null;
    let bestD = maxR;
    for (const s of shoppersRef.current) {
      if (s.floor !== floor) continue;
      const d = Math.hypot(s.x - x, s.y - y);
      if (d < bestD) {
        bestD = d;
        best = s;
      }
    }
    return best;
  };

  // --- Helper: count nearby shoppers for crowd blending ---
  const countNearbyShoppers = (
    floor: FloorId,
    x: number,
    y: number,
    maxR: number,
  ): number => {
    let count = 0;
    for (const s of shoppersRef.current) {
      if (s.floor !== floor) continue;
      if (Math.hypot(s.x - x, s.y - y) < maxR) count++;
    }
    return count;
  };

  // --- Helper: emit sound ripple & alert nearby cops on same floor ---
  const emitNoise = (
    floor: FloorId,
    x: number,
    y: number,
    radius: number,
    color: string,
  ) => {
    ripplesRef.current.push({
      floor,
      x,
      y,
      r: 14,
      maxR: radius,
      color,
      alpha: 0.72,
    });
    for (const c of copsRef.current) {
      if (c.floor !== floor || c.state === 'ALERT') continue;
      const d = Math.hypot(c.x - x, c.y - y);
      if (d < radius) {
        c.state = 'SUSPICIOUS';
        c.lkpX = x;
        c.lkpY = y;
        c.lkpFloor = floor;
        c.awareness = Math.max(c.awareness, 0.52);
        c.pauseTimer = 0.25;
      }
    }
  };

  // --- Helper: compute contextual player blend activity & disguise strength ---
  const computeContextualBlend = (
    p: PlayerSim,
    fl: FloorLayout,
    speedNow: number,
  ): {mode: PlayerBlendMode; quality: number} => {
    const nearbyShoppers = countNearbyShoppers(p.floor, p.x, p.y, 130);

    // If walking smoothly in blend mode -> Strolling shopper with tote bag!
    if (speedNow > 18) {
      const q = nearbyShoppers >= 2 ? 0.96 : nearbyShoppers === 1 ? 0.84 : 0.62;
      return {mode: 'stroll', quality: q};
    }

    // Near clothing rack -> Browsing!
    for (const pr of fl.props) {
      if (pr.kind === 'rack' && Math.hypot(pr.x - p.x, pr.y - p.y) < 92) {
        return {mode: 'browse', quality: 0.96};
      }
    }
    // Near bench or cafe table -> Sitting & sipping coffee!
    for (const pr of fl.props) {
      if (pr.kind === 'bench' && Math.hypot(pr.x - p.x, pr.y - p.y) < 90) {
        return {mode: 'coffee', quality: 0.98};
      }
    }
    for (const tb of fl.cafeTables) {
      if (Math.hypot(tb.x - p.x, tb.y - p.y) < 88) {
        return {mode: 'coffee', quality: 0.98};
      }
    }
    // Near VIP display glass -> Admiring!
    for (const vc of fl.displayCases) {
      if (Math.hypot(vc.x - p.x, vc.y - p.y) < 118) {
        return {mode: 'admire', quality: 0.92};
      }
    }
    // Near phone/selfie shoppers -> Mirror their pose!
    const nearest = findNearestShopper(p.floor, p.x, p.y, 118);
    if (nearest) {
      if (nearest.activity === 'selfie') return {mode: 'selfie', quality: 0.94};
      if (nearest.activity === 'phone') return {mode: 'phone', quality: 0.94};
      if (nearest.activity === 'coffee') return {mode: 'coffee', quality: 0.92};
      if (nearest.activity === 'browse') return {mode: 'browse', quality: 0.9};
      return {mode: 'phone', quality: 0.82};
    }

    // Standing frozen in the middle of an empty lane -> weak camouflage!
    return {mode: 'waiting', quality: 0.28};
  };

  // --- Trigger Wrong Arrest Slapstick Chaos ---
  const triggerWrongArrest = (cop: CopSim, shopper: ShopperSim) => {
    const maxStrikes = getConfig('maxStrikes');
    strikesRef.current = Math.min(maxStrikes, strikesRef.current + 1);
    cop.wrongArrestCooldown = 9;
    cop.state = 'SEARCHING';
    cop.searchTimer = 2.5;
    cop.awareness = 0.2;
    cop.inspectingCaseId = null;

    shakeTimerRef.current = 0.35;
    hitstopTimerRef.current = 0.06;
    gameAudio.playMeleePunch();
    gameAudio.playErrorBuzz();

    scoreRef.current += 250;
    spawnBurst(
      shopper.floor,
      shopper.x,
      shopper.y - 20,
      '#F5B82E',
      18,
      `WRONG ARREST! (${strikesRef.current}/${maxStrikes})`,
    );

    for (const s of shoppersRef.current) {
      if (s.floor !== shopper.floor) continue;
      const d = Math.hypot(s.x - shopper.x, s.y - shopper.y);
      if (d < 340) {
        s.panicTimer = 4.5 + Math.random() * 2;
        const ang = Math.atan2(s.y - shopper.y, s.x - shopper.x);
        s.vx = Math.cos(ang) * 180;
        s.vy = Math.sin(ang) * 180;
        s.targetX = Math.max(120, Math.min(1880, s.x + Math.cos(ang) * 320));
        s.targetY = Math.max(130, Math.min(1070, s.y + Math.sin(ang) * 320));
        s.targetFloor = s.floor;
      }
    }

    if (strikesRef.current >= maxStrikes) {
      spawnBurst(
        playerRef.current.floor,
        playerRef.current.x,
        playerRef.current.y - 36,
        '#E63946',
        16,
        'MALL LOCKDOWN!',
      );
    }
  };

  // --- Visibility Check: is world point currently visible through cutaway fog? ---
  const isPointVisibleOnFloor = (
    floor: FloorLayout,
    x: number,
    y: number,
  ): boolean => {
    const rm = getRoomAt(x, y, floor);
    if (!rm) return true;
    const alpha = roomAlphasRef.current[rm.id] ?? 0.98;
    return alpha <= 0.78;
  };

  // =========================================================================
  // UPDATE LOOP (60Hz fixed step, zero React state per frame!)
  // =========================================================================
  const update = (dt: number) => {
    animTimeRef.current += dt;
    const world = worldRef.current;
    const renderers = renderersRef.current!;

    const pa = propAnimsRef.current;
    pa.fountain = renderers.fountain.getNextState(pa.fountain, dt);
    pa.booth = renderers.fittingRoom.getNextState(pa.booth, dt);
    pa.caseAnim = renderers.displayCase.getNextState(pa.caseAnim, dt);
    pa.gate = renderers.exitGate.getNextState(pa.gate, dt);
    pa.sneaker = renderers.sneaker.getNextState(pa.sneaker, dt);
    pa.handbag = renderers.handbag.getNextState(pa.handbag, dt);
    pa.watch = renderers.watch.getNextState(pa.watch, dt);

    const status = gameStateRef.current.status;
    const pausedByUI =
      isGameMenuOpenRef.current ||
      isHowToPlayOpenRef.current ||
      activeForgeryItemRef.current !== null ||
      showJailbreakRef.current;

    if (pausedByUI) return;

    // Gentle live mall animation on START title screen (all 1F rooms softly revealed)
    if (status === 'START') {
      const f1 = world.floors[0];
      for (const rm of f1.rooms) {
        roomAlphasRef.current[rm.id] = 0.72;
      }
      const orbitAngle = animTimeRef.current * 0.14;
      const targetCamX = 1000 + Math.cos(orbitAngle) * 180 - canvasWidth / 2;
      const targetCamY = 600 + Math.sin(orbitAngle) * 90 - canvasHeight / 2;
      camRef.current.x = Math.max(
        0,
        Math.min(world.width - canvasWidth, targetCamX),
      );
      camRef.current.y = Math.max(
        0,
        Math.min(world.height - canvasHeight, targetCamY),
      );
      for (const s of shoppersRef.current) {
        if (s.floor !== 0) continue;
        s.stateTimer -= dt;
        if (s.stateTimer <= 0) {
          s.stateTimer = 2.5 + Math.random() * 4.5;
          const poi =
            f1.shopperPOIs[Math.floor(Math.random() * f1.shopperPOIs.length)];
          s.targetX = poi.x + (Math.random() - 0.5) * 90;
          s.targetY = poi.y + (Math.random() - 0.5) * 90;
          s.activity = poi.activity === 'stairs' ? 'stroll' : poi.activity;
        }
        const goal = getDoorwayAwareGoal(s.x, s.y, s.targetX, s.targetY, f1);
        const dx = goal.x - s.x;
        const dy = goal.y - s.y;
        const d = Math.hypot(dx, dy);
        if (d > 14) {
          s.vx = approach(s.vx, (dx / d) * 48 * s.pace, 7, dt);
          s.vy = approach(s.vy, (dy / d) * 48 * s.pace, 7, dt);
          s.x += s.vx * dt;
          s.y += s.vy * dt;
          s.gaitPhase += dt * 7 * s.pace;
          resolveWorldCollisions(s, 16, f1);
          s.dirHoldTimer -= dt;
          if (s.dirHoldTimer <= 0) {
            const nextDir = SpriteRenderer.get8DirFromVector(s.vx, s.vy, s.dir);
            if (nextDir !== s.dir) {
              s.dir = nextDir;
              s.dirHoldTimer = 0.14;
            }
          }
          s.anim.currentAction = `walk_${s.dir}`;
        } else {
          s.vx = approach(s.vx, 0, 10, dt);
          s.vy = approach(s.vy, 0, 10, dt);
          s.anim.currentAction = 'idle';
        }
        const sr =
          s.archetype === 'trendy'
            ? renderers.shopperTrendy
            : s.archetype === 'casual'
            ? renderers.shopperCasual
            : renderers.shopperPosh;
        s.anim = sr.getNextState(s.anim, dt);
      }
      return;
    }

    if (status !== 'PLAYING') return;

    if (hitstopTimerRef.current > 0) {
      hitstopTimerRef.current -= dt;
      return;
    }
    if (shakeTimerRef.current > 0) shakeTimerRef.current -= dt;

    // Timer countdown
    timerRef.current -= dt;
    if (timerRef.current <= 0) {
      timerRef.current = 0;
      triggerGameOver("Time's up! The Mall Expo doors locked shut.");
      return;
    }

    const p = playerRef.current;
    const ft = floorTransRef.current;

    if (ft.badgeTimer > 0) {
      ft.badgeTimer = Math.max(0, ft.badgeTimer - dt);
    }

    // Handle active crisp floor transition fade!
    if (ft.timer > 0) {
      ft.timer = Math.max(0, ft.timer - dt);
      const half = ft.duration * 0.5;
      if (!ft.switched && ft.timer <= half) {
        ft.switched = true;
        p.floor = ft.targetFloor;
        p.x = ft.targetX;
        p.y = ft.targetY;
        p.vx = 0;
        p.vy = 0;
        p.stairCooldown = 0.9;
        // Reset camera immediately on floor switch so zero swoop sickness
        camRef.current.x = Math.max(
          0,
          Math.min(world.width - canvasWidth, p.x - canvasWidth / 2),
        );
        camRef.current.y = Math.max(
          0,
          Math.min(world.height - canvasHeight, p.y - canvasHeight / 2),
        );
        // Reset room alphas on target floor so rooms start properly concealed!
        for (const rm of world.floors[p.floor].rooms) {
          roomAlphasRef.current[rm.id] = getTargetRoomRoofAlpha(rm, p.x, p.y);
        }
        ft.badgeText =
          p.floor === 0 ? '1F • GROUND ATRIUM' : '2F • UPPER MEZZANINE';
        ft.badgeTimer = 2.0;
      }
      return;
    }

    const currentFloor = world.floors[p.floor];
    const t = touchRef.current;
    const extraAssist = assistOnRef.current;
    const usingTouch = t.usingTouch;

    const interactRad =
      getConfig('interactRadius') *
      (extraAssist ? 1.25 : usingTouch ? 1.12 : 1);

    if (p.immunityTimer > 0) p.immunityTimer = Math.max(0, p.immunityTimer - dt);
    if (p.decoyCooldown > 0) p.decoyCooldown = Math.max(0, p.decoyCooldown - dt);
    if (p.stairCooldown > 0) p.stairCooldown = Math.max(0, p.stairCooldown - dt);
    if (p.squash > 0) p.squash = Math.max(0, p.squash - dt * 2.2);

    if (inspectionRef.current) {
      inspectionRef.current.timer -= dt;
      if (inspectionRef.current.timer <= 0) {
        inspectionRef.current = null;
        setInspectionPopup(null);
      }
    }

    // --- Smooth Cutaway Room Fog-of-War Fade ---
    for (const rm of currentFloor.rooms) {
      const targetA = getTargetRoomRoofAlpha(rm, p.x, p.y);
      const prevA = roomAlphasRef.current[rm.id] ?? 0.98;
      roomAlphasRef.current[rm.id] = approach(prevA, targetA, 11, dt);
    }

    // --- Player Input ---
    let targetDirX =
      (moveKeysRef.current.right ? 1 : 0) - (moveKeysRef.current.left ? 1 : 0);
    let targetDirY =
      (moveKeysRef.current.down ? 1 : 0) - (moveKeysRef.current.up ? 1 : 0);
    if (targetDirX !== 0 || targetDirY !== 0) {
      const len = Math.hypot(targetDirX, targetDirY);
      targetDirX /= len;
      targetDirY /= len;
    }

    let stickMag = 0;
    if (t.stickActive) {
      const shaped = shapeStick(
        t.stickX,
        t.stickY,
        getConfig('touchDeadZone'),
        getConfig('touchSteerExpo'),
      );
      targetDirX = shaped.x;
      targetDirY = shaped.y;
      stickMag = Math.hypot(shaped.x, shaped.y);
    }

    // Blend toggle (B key or Touch Blend TapButton) — walk freely like an NPC!
    let touchBlendPressed = false;
    if ((t.taps.blend ?? 0) > 0) {
      t.taps.blend = 0;
      touchBlendPressed = true;
    }

    if (keysRef.current.blendTogglePressed || touchBlendPressed) {
      keysRef.current.blendTogglePressed = false;
      p.blended = !p.blended;
      p.shiftBlended = false;
      p.squash = 0.2;
      if (p.blended) {
        const ctxBlend = computeContextualBlend(
          p,
          currentFloor,
          Math.hypot(p.vx, p.vy),
        );
        p.blendMode = ctxBlend.mode;
        p.blendQuality = ctxBlend.quality;
        gameAudio.playRetroJump();
        spawnBurst(
          p.floor,
          p.x,
          p.y - 10,
          '#22C55E',
          6,
          `NPC: ${BLEND_MODE_LABEL[p.blendMode]}`,
        );
      } else {
        gameAudio.playCrispClick();
      }
    } else if (keysRef.current.shift && !prevShiftHeldRef.current) {
      if (!p.blended) {
        p.blended = true;
        p.shiftBlended = true;
        gameAudio.playRetroJump();
      }
    } else if (!keysRef.current.shift && prevShiftHeldRef.current) {
      if (p.shiftBlended) {
        p.blended = false;
        p.shiftBlended = false;
      }
    }
    prevShiftHeldRef.current = keysRef.current.shift;

    // Movement speed: Blended caps smoothly to calm NPC stroll pace!
    const inputMag = Math.hypot(targetDirX, targetDirY);
    const wantsSprint =
      !p.blended && (stickMag > 0.88 || (inputMag > 0.9 && p.carriedFake !== null));
    const maxSpeed = p.blended
      ? getConfig('playerBlendSpeed')
      : wantsSprint
      ? getConfig('playerSprintSpeed')
      : getConfig('playerWalkSpeed');

    const desiredVx = targetDirX * maxSpeed;
    const desiredVy = targetDirY * maxSpeed;
    const rate =
      inputMag > 0.01 ? getConfig('steerRate') : getConfig('steerReturnRate');
    p.vx = approach(p.vx, desiredVx, rate, dt);
    p.vy = approach(p.vy, desiredVy, rate, dt);

    p.x += p.vx * dt;
    p.y += p.vy * dt;
    resolveWorldCollisions(p, 18, currentFloor);

    const speedNow = Math.hypot(p.vx, p.vy);
    p.dirHoldTimer = Math.max(0, p.dirHoldTimer - dt);
    if (speedNow > 12) {
      p.gaitPhase += dt * (p.blended ? 6.5 : 10.5);
      if (p.dirHoldTimer <= 0) {
        const nextDir = SpriteRenderer.get8DirFromVector(p.vx, p.vy, p.dir);
        if (nextDir !== p.dir) {
          p.dir = nextDir;
          p.dirHoldTimer = 0.09; // smooth hysteresis prevents frame jitter!
        }
      }
      const nextAction = renderers.player.resolveAction(
        `walk_${p.dir}`,
        'idle',
      );
      if (p.anim.currentAction !== nextAction) {
        p.anim = {currentAction: nextAction, currentFrame: 0, timer: 0};
      }
      p.stepTimer -= dt;
      if (p.stepTimer <= 0) {
        if (speedNow > 225 && !p.blended) {
          p.stepTimer = 0.3;
          gameAudio.playFootstepStone();
          emitNoise(
            p.floor,
            p.x,
            p.y,
            getConfig('squeakHearingRadius') * 0.65,
            '#F59E0B',
          );
        } else {
          p.stepTimer = 0.5;
        }
      }
    } else if (p.anim.currentAction !== 'idle') {
      p.anim = {currentAction: 'idle', currentFrame: 0, timer: 0};
    }
    p.anim = renderers.player.getNextState(p.anim, dt);

    // Live contextual camouflage update when Blended
    if (p.blended) {
      const ctxBlend = computeContextualBlend(p, currentFloor, speedNow);
      p.blendMode = ctxBlend.mode;
      p.blendQuality = ctxBlend.quality;
    } else {
      p.blendQuality = 0;
    }

    // --- Escalator / Stair Floor Transition Check ---
    if (p.stairCooldown <= 0) {
      for (const esc of currentFloor.escalators) {
        if (
          Math.abs(p.x - esc.x) < esc.w * 0.45 &&
          Math.abs(p.y - esc.y) < esc.h * 0.4
        ) {
          ft.timer = ft.duration;
          ft.switched = false;
          ft.targetFloor = esc.targetFloor;
          ft.targetX = esc.landingX;
          ft.targetY = esc.landingY;
          p.stairCooldown = 0.9;
          gameAudio.playFootstepStone();
          window.setTimeout(() => gameAudio.playFootstepStone(), 90);
          return;
        }
      }
    }

    // --- Context Interaction Checks ---
    const swappedIds = Object.keys(swappedRef.current) as TargetItemId[];
    const allSwapped = swappedIds.length >= TARGET_ITEMS.length;

    let nearestBooth = null as (typeof currentFloor.fittingRooms)[number] | null;
    let boothDist = interactRad;
    for (const b of currentFloor.fittingRooms) {
      const d = Math.hypot(p.x - b.x, p.y - b.y);
      if (d < boothDist) {
        boothDist = d;
        nearestBooth = b;
      }
    }

    let nearestCase = null as (typeof currentFloor.displayCases)[number] | null;
    let caseDist = interactRad;
    for (const c of currentFloor.displayCases) {
      const d = Math.hypot(p.x - c.x, p.y - c.y);
      if (d < caseDist) {
        caseDist = d;
        nearestCase = c;
      }
    }

    const exitDist = currentFloor.exitGate
      ? Math.hypot(
          p.x - currentFloor.exitGate.x,
          p.y - (currentFloor.exitGate.y + 38),
        )
      : Infinity;
    const nearExit = currentFloor.exitGate !== null && exitDist < interactRad + 28;

    let contextHint: string | null = null;
    if (allSwapped && nearExit) {
      contextHint = 'ESCAPE EXIT!';
    } else if (
      nearestCase &&
      p.carriedFake &&
      p.carriedFake.itemId === nearestCase.itemId &&
      !swappedRef.current[nearestCase.itemId]
    ) {
      contextHint = `SWAP ${nearestCase.itemId.toUpperCase()}!`;
    } else if (nearestBooth && !p.carriedFake && !allSwapped) {
      contextHint = 'SKETCH FAKE!';
    } else if (nearestBooth && p.carriedFake) {
      contextHint = 'RE-SKETCH?';
    }

    // Action button edge check
    let touchActPressed = false;
    if ((t.taps.action ?? 0) > 0) {
      t.taps.action = 0;
      touchActPressed = true;
    }
    const actionFired = keysRef.current.actionPressed || touchActPressed;
    keysRef.current.actionPressed = false;

    if (actionFired) {
      if (allSwapped && nearExit) {
        triggerVictory();
        return;
      }
      if (
        nearestCase &&
        p.carriedFake &&
        p.carriedFake.itemId === nearestCase.itemId &&
        !swappedRef.current[nearestCase.itemId]
      ) {
        const art = p.carriedFake;
        swappedRef.current[art.itemId] = art;
        p.carriedFake = null;
        p.blended = false;
        p.shiftBlended = false;
        p.squash = 0.35;
        const swapBonus =
          getConfig('scorePerSwap') + Math.round(art.humorScore * 4);
        scoreRef.current += swapBonus;
        shakeTimerRef.current = 0.2;
        gameAudio.playCoinPickup();
        gameAudio.playPowerupChime();
        spawnBurst(
          p.floor,
          nearestCase.x,
          nearestCase.y - 36,
          '#F5B82E',
          24,
          `SWAPPED! +${swapBonus}`,
        );
        if (Object.keys(swappedRef.current).length >= TARGET_ITEMS.length) {
          spawnBurst(
            p.floor,
            p.x,
            p.y - 45,
            '#22C55E',
            18,
            p.floor === 1 ? 'EXIT OPEN! ▼ 1F!' : 'EXIT OPEN! RUN NORTH!',
          );
        }
      } else if (nearestBooth && !allSwapped) {
        const nextItem = TARGET_ITEMS.find(
          (item) => !swappedRef.current[item.id],
        );
        if (nextItem) {
          p.blended = false;
          p.shiftBlended = false;
          p.vx = 0;
          p.vy = 0;
          gameAudio.playConfirmSelect();
          setActiveForgeryItem(nextItem.id);
          return;
        }
      } else if (p.decoyCooldown <= 0) {
        p.decoyCooldown = getConfig('decoyCooldown');
        const ang = Math.atan2(
          p.vy || (p.dir.includes('s') ? 1 : p.dir.includes('n') ? -1 : 0),
          p.vx || (p.dir.includes('e') ? 1 : p.dir.includes('w') ? -1 : 0),
        );
        decoysRef.current.push({
          floor: p.floor,
          x: p.x,
          y: p.y - 10,
          vx: Math.cos(ang) * 280,
          vy: Math.sin(ang) * 280,
          life: 4.5,
          pulseTimer: 0.35,
        });
        p.squash = 0.2;
        gameAudio.playRetroJump();
        spawnBurst(p.floor, p.x, p.y - 18, '#18A999', 8, 'DECOY!');
      } else {
        gameAudio.playCrispClick();
      }
    }

    if (allSwapped && currentFloor.exitGate && exitDist < 58) {
      triggerVictory();
      return;
    }

    // --- Update Decoy Balls ---
    for (let i = decoysRef.current.length - 1; i >= 0; i--) {
      const d = decoysRef.current[i];
      const dfl = world.floors[d.floor];
      d.life -= dt;
      d.x += d.vx * dt;
      d.y += d.vy * dt;
      d.vx *= Math.pow(0.18, dt);
      d.vy *= Math.pow(0.18, dt);
      resolveWorldCollisions(d, 10, dfl);
      d.pulseTimer -= dt;
      if (d.pulseTimer <= 0) {
        d.pulseTimer = 0.9;
        emitNoise(
          d.floor,
          d.x,
          d.y,
          getConfig('squeakHearingRadius') * 1.15,
          '#18A999',
        );
        if (d.floor === p.floor) gameAudio.playCrispClick();
      }
      if (d.life <= 0) decoysRef.current.splice(i, 1);
    }

    // --- Update Living AI Shoppers (both floors!) ---
    for (const s of shoppersRef.current) {
      const fl = world.floors[s.floor];
      if (s.stairCooldown > 0) s.stairCooldown -= dt;
      if (s.panicTimer > 0) s.panicTimer -= dt;
      if (s.selfieFlashTimer > 0) {
        s.selfieFlashTimer = Math.max(0, s.selfieFlashTimer - dt);
      }
      if (s.activity === 'selfie' && s.panicTimer <= 0) {
        s.selfieCooldown -= dt;
        if (s.selfieCooldown <= 0) {
          s.selfieCooldown = 4 + Math.random() * 5.5;
          s.selfieFlashTimer = 0.28;
        }
      }

      // Check escalator transition for shoppers riding between 1F <-> 2F
      if (s.stairCooldown <= 0 && s.targetFloor !== s.floor && s.panicTimer <= 0) {
        for (const esc of fl.escalators) {
          if (Math.hypot(s.x - esc.x, s.y - esc.y) < 42) {
            s.floor = esc.targetFloor;
            s.x = esc.landingX;
            s.y = esc.landingY;
            s.stairCooldown = 14 + Math.random() * 10;
            const nextFl = world.floors[s.floor];
            const pois = nextFl.shopperPOIs.filter((k) => k.activity !== 'stairs');
            const poi = pois[Math.floor(Math.random() * pois.length)];
            s.targetX = poi.x;
            s.targetY = poi.y;
            s.activity = poi.activity;
            break;
          }
        }
      }

      const activeFl = world.floors[s.floor];
      s.stateTimer -= dt;
      if (s.stateTimer <= 0) {
        s.stateTimer = 3.2 + Math.random() * 6.0;
        // 15% chance to take escalator to the other floor!
        if (s.stairCooldown <= 0 && Math.random() < 0.16 && s.panicTimer <= 0) {
          const esc =
            activeFl.escalators[
              Math.floor(Math.random() * activeFl.escalators.length)
            ];
          s.targetFloor = esc.targetFloor;
          s.targetX = esc.x;
          s.targetY = esc.y;
          s.activity = 'stairs';
        } else {
          const poi =
            activeFl.shopperPOIs[
              Math.floor(Math.random() * activeFl.shopperPOIs.length)
            ];
          s.targetFloor = s.floor;
          s.targetX = poi.x + (Math.random() - 0.5) * 34;
          s.targetY = poi.y + (Math.random() - 0.5) * 34;
          s.activity = poi.activity === 'stairs' ? 'stroll' : poi.activity;
        }
      }

      const goal = getDoorwayAwareGoal(s.x, s.y, s.targetX, s.targetY, activeFl);
      const dx = goal.x - s.x;
      const dy = goal.y - s.y;
      const dist = Math.hypot(dx, dy);
      const moveSpd = (s.panicTimer > 0 ? 155 : 52) * s.pace;

      if (dist > 16) {
        let steerX = (dx / dist) * moveSpd;
        let steerY = (dy / dist) * moveSpd;
        // Gentle crowd separation from close neighbors (prevents stacking!)
        if (s.floor === p.floor) {
          for (let j = 0; j < shoppersRef.current.length; j += 2) {
            const o = shoppersRef.current[j];
            if (o.id === s.id || o.floor !== s.floor) continue;
            const ox = s.x - o.x;
            const oy = s.y - o.y;
            const od = Math.hypot(ox, oy);
            if (od > 1 && od < 32) {
              const push = (32 - od) * 1.4;
              steerX += (ox / od) * push;
              steerY += (oy / od) * push;
            }
          }
        }
        s.vx = approach(s.vx, steerX, 6.5, dt);
        s.vy = approach(s.vy, steerY, 6.5, dt);
        s.x += s.vx * dt;
        s.y += s.vy * dt;
        s.gaitPhase += dt * (s.panicTimer > 0 ? 13 : 6.8) * s.pace;
        resolveWorldCollisions(s, 15, activeFl);

        s.dirHoldTimer -= dt;
        if (s.dirHoldTimer <= 0) {
          const nextDir = SpriteRenderer.get8DirFromVector(s.vx, s.vy, s.dir);
          if (nextDir !== s.dir) {
            s.dir = nextDir;
            s.dirHoldTimer = 0.16; // crisp hysteresis eliminates spinning!
          }
        }
        s.anim.currentAction = `walk_${s.dir}`;
      } else {
        s.vx = approach(s.vx, 0, 10, dt);
        s.vy = approach(s.vy, 0, 10, dt);
        s.anim.currentAction = 'idle';
      }

      if (s.floor === p.floor) {
        const sr =
          s.archetype === 'trendy'
            ? renderers.shopperTrendy
            : s.archetype === 'casual'
            ? renderers.shopperCasual
            : renderers.shopperPosh;
        s.anim = sr.getNextState(s.anim, dt);
      }
    }

    // --- Update Mall Security Officers (Both Floors + Doorway Pathing + Stairs!) ---
    const focalRange = getConfig('visionFocalRange') * (extraAssist ? 0.85 : 1);
    const periphRange =
      getConfig('visionPeripheralRange') * (extraAssist ? 0.85 : 1);
    const chaseMult = getConfig('alertChaseMultiplier');
    const fillBase =
      getConfig('awarenessGraceFillRate') * (extraAssist ? 0.78 : 1);
    const captainActiveBoost =
      swappedIds.length >= 1 || strikesRef.current >= 2 ? 1.15 : 0.88;

    let anyAlert = false;

    for (const c of copsRef.current) {
      const cfl = world.floors[c.floor];
      if (c.wrongArrestCooldown > 0) {
        c.wrongArrestCooldown = Math.max(0, c.wrongArrestCooldown - dt);
      }
      if (c.stairCooldown > 0) c.stairCooldown -= dt;
      if (c.floorRoamTimer > 0) c.floorRoamTimer -= dt;

      const baseSpd =
        (c.isCaptain
          ? getConfig('captainCopSpeed') * captainActiveBoost
          : getConfig('patrolCopSpeed')) * (extraAssist ? 0.86 : 1);

      // Vision check (same floor + wall LOS occlusion!)
      let playerDetectedVisual = false;
      let inFocal = false;
      const sameFloor = c.floor === p.floor;
      const distP = sameFloor ? Math.hypot(p.x - c.x, p.y - c.y) : Infinity;

      if (sameFloor && p.immunityTimer <= 0) {
        const angleToP = Math.atan2(p.y - c.y, p.x - c.x);
        const angleDiff = Math.abs(normalizeAngle(angleToP - c.facingAngle));
        inFocal = distP < focalRange && angleDiff < (c.isCaptain ? 0.42 : 0.34);
        const inPeriph =
          distP < periphRange && angleDiff < (c.isCaptain ? 0.92 : 0.78);
        if (
          (inFocal || inPeriph) &&
          hasLineOfSight(c.x, c.y - 12, p.x, p.y - 12, cfl)
        ) {
          // True Contextual Blend Reward!
          if (p.blended && p.blendQuality >= 0.78) {
            // Ignored unless practically right in front of the guard's face!
            if (inFocal && distP < 82) {
              playerDetectedVisual = true;
            }
          } else {
            playerDetectedVisual = true;
          }
        }
      }

      if (playerDetectedVisual) {
        let mult = inFocal ? 1.45 : 0.65;
        if (p.blended) {
          mult *= p.blendQuality >= 0.78 ? 0.25 : 0.75;
        } else if (speedNow > 215) {
          mult *= 1.55; // sprinting unblended fills rapidly!
        } else if (speedNow > 120) {
          mult *= 1.05;
        }
        c.awareness = Math.min(1, c.awareness + fillBase * mult * dt);
        c.lkpX = p.x;
        c.lkpY = p.y;
        c.lkpFloor = p.floor;
        if (c.awareness >= 1 && c.state !== 'ALERT') {
          c.state = 'ALERT';
          everAlertedRef.current = true;
          gameAudio.playErrorBuzz();
          spawnBurst(c.floor, c.x, c.y - 46, '#E63946', 8, 'HEY!');
        } else if (c.awareness >= 0.35 && c.state === 'UNAWARE') {
          c.state = 'SUSPICIOUS';
        }
      } else {
        c.awareness = Math.max(0, c.awareness - dt * 0.28);
        if (c.state === 'ALERT' && c.awareness < 0.72) {
          c.state = 'SEARCHING';
          c.searchTimer = 3.2;
        }
      }

      if (c.state === 'ALERT' && c.floor === p.floor) anyAlert = true;

      // Inspect nearby swapped VIP cases on officer's floor!
      if (c.state === 'UNAWARE' && !c.inspectingCaseId) {
        for (const vc of cfl.displayCases) {
          const fake = swappedRef.current[vc.itemId];
          if (!fake || c.lastKnownCaseFake.has(vc.itemId)) continue;
          const dc = Math.hypot(c.x - vc.x, c.y - vc.y);
          if (dc < 130) {
            c.inspectingCaseId = vc.itemId;
            c.inspectTimer = 2.8;
            c.lastKnownCaseFake.add(vc.itemId);
            if (c.floor === p.floor) {
              const reaction =
                fake.coverage >= 26
                  ? 'Hmm... seems legit?'
                  : fake.coverage >= 10
                  ? 'Wait a second...'
                  : 'IS THAT CRAYON?!';
              const pop: InspectionState = {
                art: fake,
                reactionText: reaction,
                isCaptain: c.isCaptain,
                timer: 3.4,
              };
              inspectionRef.current = pop;
              setInspectionPopup(pop);
              hitstopTimerRef.current = 0.05;
              gameAudio.playShieldBlock();
            }
            if (fake.coverage < 24) {
              c.state = 'SUSPICIOUS';
              c.awareness = 0.65;
            }
            break;
          }
        }
      }

      // Movement FSM with doorway pathing & occasional Captain escalator patrol!
      let goalX = c.x;
      let goalY = c.y;
      let moveSpd = 0;

      if (c.inspectingCaseId) {
        c.inspectTimer -= dt;
        const vc = cfl.displayCases.find((k) => k.itemId === c.inspectingCaseId);
        if (vc) {
          c.facingAngle = Math.atan2(vc.y - c.y, vc.x - c.x);
        }
        if (c.inspectTimer <= 0) c.inspectingCaseId = null;
      } else if (c.state === 'ALERT') {
        if (c.floor === p.floor) {
          goalX = playerDetectedVisual ? p.x : c.lkpX;
          goalY = playerDetectedVisual ? p.y : c.lkpY;
          moveSpd = baseSpd * chaseMult;
        } else {
          // Head toward nearest escalator to follow player if alerted!
          let esc = cfl.escalators[0];
          let escD = Math.hypot(c.x - esc.x, c.y - esc.y);
          for (const cand of cfl.escalators) {
            const d = Math.hypot(c.x - cand.x, c.y - cand.y);
            if (d < escD) {
              escD = d;
              esc = cand;
            }
          }
          goalX = esc.x;
          goalY = esc.y;
          moveSpd = baseSpd * 1.1;
          if (escD < 42 && c.stairCooldown <= 0) {
            c.floor = esc.targetFloor;
            c.x = esc.landingX;
            c.y = esc.landingY;
            c.stairCooldown = 6;
            c.state = 'SEARCHING';
            c.searchTimer = 3.0;
          }
        }
      } else if (c.state === 'SUSPICIOUS') {
        goalX = c.lkpX;
        goalY = c.lkpY;
        moveSpd = baseSpd * 1.1;
        if (Math.hypot(goalX - c.x, goalY - c.y) < 34) {
          if (c.wrongArrestCooldown <= 0) {
            const victim = findNearestShopper(c.floor, c.x, c.y, 76);
            if (victim && distP > 75) {
              triggerWrongArrest(c, victim);
            } else {
              c.state = 'SEARCHING';
              c.searchTimer = 2.8;
            }
          } else {
            c.state = 'SEARCHING';
            c.searchTimer = 2.8;
          }
        }
      } else if (c.state === 'SEARCHING') {
        c.searchTimer -= dt;
        c.facingAngle += Math.sin(animTimeRef.current * 3.4) * dt * 2.1;
        if (c.searchTimer <= 0) c.state = 'UNAWARE';
      } else if (c.isCaptain && c.floorRoamTimer <= 0 && c.stairCooldown <= 0) {
        // Captain periodically rides escalators between 1F and 2F!
        const esc = cfl.escalators[0];
        goalX = esc.x;
        goalY = esc.y;
        moveSpd = baseSpd;
        if (Math.hypot(c.x - esc.x, c.y - esc.y) < 42) {
          c.floor = esc.targetFloor;
          c.x = esc.landingX;
          c.y = esc.landingY;
          c.stairCooldown = 8;
          c.floorRoamTimer = 26;
          c.routeIndex = 0;
          c.waypointIndex = 0;
        }
      } else {
        const route = cfl.patrolRoutes[c.routeIndex % cfl.patrolRoutes.length];
        const wp = route[c.waypointIndex % route.length];
        goalX = wp.x;
        goalY = wp.y;
        const dw = Math.hypot(goalX - c.x, goalY - c.y);
        if (c.pauseTimer > 0) {
          c.pauseTimer -= dt;
          c.facingAngle +=
            Math.sin(animTimeRef.current * 2 + c.routeIndex) * dt * 0.85;
        } else if (dw < 28) {
          c.waypointIndex = (c.waypointIndex + 1) % route.length;
          c.pauseTimer = 0.7 + Math.random() * 0.8;
        } else {
          moveSpd = baseSpd;
        }
      }

      if (moveSpd > 0) {
        const activeFl = world.floors[c.floor];
        const steerTarget = getDoorwayAwareGoal(c.x, c.y, goalX, goalY, activeFl);
        const dx = steerTarget.x - c.x;
        const dy = steerTarget.y - c.y;
        const d = Math.hypot(dx, dy);
        if (d > 4) {
          c.vx = approach(c.vx, (dx / d) * moveSpd, 7, dt);
          c.vy = approach(c.vy, (dy / d) * moveSpd, 7, dt);
          c.x += c.vx * dt;
          c.y += c.vy * dt;
          resolveWorldCollisions(c, 22, activeFl);
          const wantAngle = Math.atan2(c.vy, c.vx);
          c.facingAngle +=
            normalizeAngle(wantAngle - c.facingAngle) * Math.min(1, dt * 6);
          c.dirHoldTimer = Math.max(0, c.dirHoldTimer - dt);
          if (c.dirHoldTimer <= 0) {
            const nextDir = SpriteRenderer.get8DirFromVector(c.vx, c.vy, c.dir);
            if (nextDir !== c.dir) {
              c.dir = nextDir;
              c.dirHoldTimer = 0.14;
            }
          }
          c.anim.currentAction = `walk_${c.dir}`;
        }
      } else {
        c.vx = approach(c.vx, 0, 10, dt);
        c.vy = approach(c.vy, 0, 10, dt);
        c.anim.currentAction = 'idle';
      }

      if (c.floor === p.floor) {
        const copRenderer = c.isCaptain
          ? renderers.captainCop
          : renderers.patrolCop;
        c.anim = copRenderer.getNextState(c.anim, dt);
      }

      // Capture check (same floor only!)
      if (
        c.floor === p.floor &&
        c.state === 'ALERT' &&
        p.immunityTimer <= 0 &&
        Math.hypot(c.x - p.x, c.y - p.y) < 38
      ) {
        const maxEscapes = getConfig('maxJailbreaks');
        if (escapesUsedRef.current >= maxEscapes) {
          triggerGameOver('Busted a 3rd time! Banned from the Grand Mall!');
          return;
        }
        shakeTimerRef.current = 0.4;
        gameAudio.playJumpLandingThud();
        c.state = 'SEARCHING';
        c.searchTimer = 2.5;
        setShowJailbreak(true);
        return;
      }
    }

    // --- Update Ripples & Particles ---
    for (let i = ripplesRef.current.length - 1; i >= 0; i--) {
      const rp = ripplesRef.current[i];
      rp.r += dt * 210;
      rp.alpha = Math.max(0, 1 - rp.r / rp.maxR) * 0.7;
      if (rp.r >= rp.maxR) ripplesRef.current.splice(i, 1);
    }
    for (let i = particlesRef.current.length - 1; i >= 0; i--) {
      const pt = particlesRef.current[i];
      pt.life -= dt;
      pt.x += pt.vx * dt;
      pt.y += pt.vy * dt;
      if (!pt.text) pt.vy += 120 * dt;
      if (pt.life <= 0) particlesRef.current.splice(i, 1);
    }

    // --- Smooth Look-Ahead Camera Clamped to World Bounds ---
    const desiredCamX = Math.max(
      0,
      Math.min(world.width - canvasWidth, p.x + p.vx * 0.22 - canvasWidth / 2),
    );
    const desiredCamY = Math.max(
      0,
      Math.min(
        world.height - canvasHeight,
        p.y + p.vy * 0.22 - canvasHeight / 2,
      ),
    );
    camRef.current.x = approach(camRef.current.x, desiredCamX, 6.8, dt);
    camRef.current.y = approach(camRef.current.y, desiredCamY, 6.8, dt);

    // --- Throttle HUD React state updates (~8Hz) ---
    hudSyncTimerRef.current -= dt;
    if (hudSyncTimerRef.current <= 0) {
      hudSyncTimerRef.current = 0.12;
      const curRoom = getRoomAt(p.x, p.y, currentFloor);
      setHud({
        floor: p.floor,
        roomLabel: curRoom
          ? curRoom.name
          : p.floor === 0
          ? 'GRAND ATRIUM'
          : 'UPPER MEZZANINE',
        timer: Math.ceil(timerRef.current),
        score: Math.round(scoreRef.current),
        strikes: strikesRef.current,
        maxStrikes: getConfig('maxStrikes'),
        swappedIds,
        carriedItemId: p.carriedFake?.itemId ?? null,
        blended: p.blended,
        blendMode: p.blendMode,
        blendQuality: p.blendQuality,
        decoyReady: p.decoyCooldown <= 0,
        alertActive: anyAlert,
        contextHint,
        escapesUsed: escapesUsedRef.current,
      });
      if (Math.round(scoreRef.current) !== gameStateRef.current.score) {
        setGameState((prev) => ({
          ...prev,
          score: Math.round(scoreRef.current),
          timer: Math.ceil(timerRef.current),
        }));
      }
    }
  };

  // =========================================================================
  // DRAW LOOP (Walls, Escalators, Raycast Cones, Room Fog-of-War, Props!)
  // =========================================================================
  const draw = (ctx: CanvasRenderingContext2D) => {
    prepareCanvas(ctx, canvasWidth, canvasHeight);
    ctx.imageSmoothingEnabled = true;

    const world = worldRef.current;
    const renderers = renderersRef.current!;
    const p = playerRef.current;
    const pa = propAnimsRef.current;
    const tNow = animTimeRef.current;
    const activeFloorId: FloorId =
      gameStateRef.current.status === 'START' ? 0 : p.floor;
    const fl = world.floors[activeFloorId];

    ctx.fillStyle = '#252B3F';
    ctx.fillRect(0, 0, canvasWidth, canvasHeight);

    const shakeX = shakeTimerRef.current > 0 ? (Math.random() - 0.5) * 9 : 0;
    const shakeY = shakeTimerRef.current > 0 ? (Math.random() - 0.5) * 9 : 0;
    const camX = Math.round(camRef.current.x + shakeX);
    const camY = Math.round(camRef.current.y + shakeY);

    ctx.save();
    ctx.translate(-camX, -camY);

    // 1. Pre-rendered luxury floor for current level (1F or 2F)
    const floorBuf = floorCanvasesRef.current[activeFloorId];
    if (floorBuf) {
      ctx.drawImage(floorBuf, 0, 0);
    } else {
      ctx.fillStyle = THEME.floorCream;
      ctx.fillRect(0, 0, fl.width, fl.height);
    }

    // 2. Animated Escalators / Grand Staircases with scrolling treads & golden chevrons!
    for (const esc of fl.escalators) {
      const ex = esc.x - esc.w / 2;
      const ey = esc.y - esc.h / 2;
      const goingUp = esc.targetFloor === 1;
      ctx.save();
      // Landing frame shadow
      ctx.fillStyle = 'rgba(29,34,51,0.2)';
      ctx.beginPath();
      ctx.roundRect(ex - 4, ey - 2, esc.w + 8, esc.h + 8, 12);
      ctx.fill();

      // Metallic deck
      ctx.fillStyle = '#475569';
      ctx.strokeStyle = '#1D2233';
      ctx.lineWidth = 3;
      ctx.beginPath();
      ctx.roundRect(ex, ey, esc.w, esc.h, 10);
      ctx.fill();
      ctx.stroke();

      // Scrolling stair treads
      ctx.save();
      ctx.beginPath();
      ctx.roundRect(ex + 8, ey + 8, esc.w - 16, esc.h - 16, 6);
      ctx.clip();
      const treadStep = 14;
      const scroll = ((tNow * 34 * (goingUp ? -1 : 1)) % treadStep + treadStep) % treadStep;
      for (let ty = ey - treadStep + scroll; ty < ey + esc.h + treadStep; ty += treadStep) {
        ctx.fillStyle = '#64748B';
        ctx.fillRect(ex + 8, ty, esc.w - 16, 6);
        ctx.fillStyle = '#334155';
        ctx.fillRect(ex + 8, ty + 6, esc.w - 16, 2);
      }
      // Subtle amber chevron arrows inside treads
      ctx.strokeStyle = '#F6C85F';
      ctx.lineWidth = 3.5;
      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';
      for (let ci = 0; ci < 3; ci++) {
        const cy =
          ey +
          28 +
          ((ci * 34 + (tNow * 42 * (goingUp ? -1 : 1)) + 102) % 102) -
          8;
        ctx.beginPath();
        if (goingUp) {
          ctx.moveTo(esc.x - 14, cy + 7);
          ctx.lineTo(esc.x, cy - 5);
          ctx.lineTo(esc.x + 14, cy + 7);
        } else {
          ctx.moveTo(esc.x - 14, cy - 5);
          ctx.lineTo(esc.x, cy + 7);
          ctx.lineTo(esc.x + 14, cy - 5);
        }
        ctx.stroke();
      }
      ctx.restore();

      // Brushed brass side rails
      ctx.fillStyle = '#D9A441';
      ctx.fillRect(ex - 2, ey + 4, 8, esc.h - 8);
      ctx.fillRect(ex + esc.w - 6, ey + 4, 8, esc.h - 8);

      // Clear glowing Floor Tag Badge above escalator
      const tagText = goingUp ? '▲ 2F' : '▼ 1F';
      const by = ey - 16 + Math.sin(tNow * 5) * 2.5;
      ctx.fillStyle = goingUp ? '#18A999' : '#2D5FD1';
      ctx.strokeStyle = '#1D2233';
      ctx.lineWidth = 2.5;
      ctx.beginPath();
      ctx.roundRect(esc.x - 28, by - 12, 56, 22, 8);
      ctx.fill();
      ctx.stroke();
      ctx.font = `900 12px ${THEME.displayFont}`;
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillStyle = '#FFFFFF';
      ctx.fillText(tagText, esc.x, by - 0.5);
      ctx.restore();
    }

    // 3. Floor Sound Ripples (hidden inside opaque rooms!)
    for (const rp of ripplesRef.current) {
      if (rp.floor !== activeFloorId) continue;
      if (!isPointVisibleOnFloor(fl, rp.x, rp.y)) continue;
      ctx.save();
      ctx.beginPath();
      ctx.arc(rp.x, rp.y, Math.max(0, rp.r), 0, Math.PI * 2);
      ctx.strokeStyle = rp.color;
      ctx.globalAlpha = rp.alpha;
      ctx.lineWidth = 3.5;
      ctx.stroke();
      ctx.restore();
    }

    // 4. Wall-Occluded Cop Vision Cones (raycasted so walls block light cleanly!)
    const focalRange =
      getConfig('visionFocalRange') * (assistOnRef.current ? 0.85 : 1);
    const periphRange =
      getConfig('visionPeripheralRange') * (assistOnRef.current ? 0.85 : 1);

    for (const c of copsRef.current) {
      if (c.floor !== activeFloorId) continue;
      if (!isPointVisibleOnFloor(fl, c.x, c.y)) continue;
      const coneColor =
        c.state === 'ALERT'
          ? 'rgba(230, 57, 70, 0.28)'
          : c.state === 'SUSPICIOUS'
          ? 'rgba(245, 158, 11, 0.26)'
          : 'rgba(245, 184, 46, 0.19)';
      const borderColor =
        c.state === 'ALERT'
          ? 'rgba(230, 57, 70, 0.65)'
          : c.state === 'SUSPICIOUS'
          ? 'rgba(245, 158, 11, 0.58)'
          : 'rgba(217, 164, 65, 0.45)';

      const periphHalf = c.isCaptain ? 0.92 : 0.78;
      const focalHalf = c.isCaptain ? 0.42 : 0.34;

      const pPts = traceVisionConePoints(
        c.x,
        c.y - 6,
        c.facingAngle,
        periphHalf,
        periphRange,
        fl,
        16,
      );
      ctx.save();
      ctx.beginPath();
      pPts.forEach((pt, idx) =>
        idx === 0 ? ctx.moveTo(pt.x, pt.y) : ctx.lineTo(pt.x, pt.y),
      );
      ctx.closePath();
      ctx.fillStyle = coneColor;
      ctx.fill();
      ctx.strokeStyle = borderColor;
      ctx.lineWidth = 2;
      ctx.setLineDash([7, 5]);
      ctx.stroke();
      ctx.setLineDash([]);

      const fPts = traceVisionConePoints(
        c.x,
        c.y - 6,
        c.facingAngle,
        focalHalf,
        focalRange,
        fl,
        12,
      );
      ctx.beginPath();
      fPts.forEach((pt, idx) =>
        idx === 0 ? ctx.moveTo(pt.x, pt.y) : ctx.lineTo(pt.x, pt.y),
      );
      ctx.closePath();
      ctx.fillStyle =
        c.state === 'ALERT'
          ? 'rgba(230, 57, 70, 0.25)'
          : 'rgba(255, 240, 175, 0.28)';
      ctx.fill();
      ctx.restore();

      if (c.state === 'SUSPICIOUS' || c.state === 'SEARCHING') {
        ctx.save();
        ctx.beginPath();
        ctx.arc(c.lkpX, c.lkpY, 16, 0, Math.PI * 2);
        ctx.strokeStyle = '#F59E0B';
        ctx.lineWidth = 2.5;
        ctx.setLineDash([5, 4]);
        ctx.stroke();
        ctx.restore();
      }
    }

    // 5. Interactive Floor Rings
    const swappedIds = Object.keys(swappedRef.current) as TargetItemId[];
    const allSwapped = swappedIds.length >= TARGET_ITEMS.length;
    const pulse = 0.5 + 0.5 * Math.sin(tNow * 5);

    for (const b of fl.fittingRooms) {
      if (!isPointVisibleOnFloor(fl, b.x, b.y)) continue;
      ctx.save();
      ctx.beginPath();
      ctx.ellipse(b.x, b.y - 2, 48 + pulse * 6, 20 + pulse * 3, 0, 0, Math.PI * 2);
      ctx.fillStyle = 'rgba(24, 169, 153, 0.22)';
      ctx.fill();
      ctx.strokeStyle = '#18A999';
      ctx.lineWidth = 2.5;
      ctx.stroke();
      ctx.restore();
    }

    for (const vc of fl.displayCases) {
      if (!isPointVisibleOnFloor(fl, vc.x, vc.y)) continue;
      const done = Boolean(swappedRef.current[vc.itemId]);
      const match = p.carriedFake?.itemId === vc.itemId;
      ctx.save();
      ctx.beginPath();
      ctx.ellipse(
        vc.x,
        vc.y - 2,
        match ? 58 + pulse * 8 : 50 + pulse * 5,
        22 + pulse * 3,
        0,
        0,
        Math.PI * 2,
      );
      ctx.fillStyle = done
        ? 'rgba(34, 197, 94, 0.22)'
        : match
        ? 'rgba(242, 100, 68, 0.32)'
        : 'rgba(245, 184, 46, 0.25)';
      ctx.fill();
      ctx.strokeStyle = done ? '#22C55E' : match ? '#F26444' : '#D9A441';
      ctx.lineWidth = match ? 3.5 : 2.5;
      ctx.stroke();
      ctx.restore();
    }

    if (fl.exitGate) {
      ctx.save();
      ctx.beginPath();
      ctx.roundRect(fl.exitGate.x - 74, fl.exitGate.y + 4, 148, 66, 18);
      ctx.fillStyle = allSwapped
        ? `rgba(34, 197, 94, ${0.28 + pulse * 0.25})`
        : 'rgba(148, 163, 184, 0.16)';
      ctx.fill();
      ctx.strokeStyle = allSwapped ? '#22C55E' : '#94A3B8';
      ctx.lineWidth = allSwapped ? 4 : 2;
      ctx.stroke();
      ctx.restore();
    }

    // 6. Y-Sorted Draw List (respecting room privacy occlusion!)
    const drawList: Array<{sortY: number; drawFn: () => void}> = [];

    // Fountain (1F)
    if (fl.fountain) {
      const fW = getConfig('assetFountainWidth');
      const fH = getConfig('assetFountainHeight');
      const f = fl.fountain;
      drawList.push({
        sortY: f.y + 22,
        drawFn: () => {
          ctx.fillStyle = 'rgba(29,34,51,0.16)';
          ctx.beginPath();
          ctx.ellipse(f.x, f.y + 16, 94, 38, 0, 0, Math.PI * 2);
          ctx.fill();
          renderers.fountain.draw(
            ctx,
            pa.fountain,
            f.x - fW / 2,
            f.y - fH + 56,
            fW,
            fH,
            assets,
          );
        },
      });
    }

    // Exit Gate (1F)
    if (fl.exitGate) {
      const gW = getConfig('assetExitGateWidth');
      const gH = getConfig('assetExitGateHeight');
      const eg = fl.exitGate;
      drawList.push({
        sortY: eg.y,
        drawFn: () => {
          renderers.exitGate.draw(
            ctx,
            pa.gate,
            eg.x - gW / 2,
            eg.y - gH + 34,
            gW,
            gH,
            assets,
          );
          if (allSwapped) {
            ctx.save();
            ctx.font = `900 18px ${THEME.displayFont}`;
            ctx.textAlign = 'center';
            ctx.fillStyle = '#FFFFFF';
            ctx.strokeStyle = '#1D2233';
            ctx.lineWidth = 5;
            const labelY = eg.y - 102 + Math.sin(tNow * 8) * 4;
            ctx.strokeText('EXIT OPEN!', eg.x, labelY);
            ctx.fillText('EXIT OPEN!', eg.x, labelY);
            ctx.restore();
          }
        },
      });
    }

    // Cafe Tables (cozy round tables with tiny coffee mugs!)
    for (const tb of fl.cafeTables) {
      if (!isPointVisibleOnFloor(fl, tb.x, tb.y)) continue;
      drawList.push({
        sortY: tb.y + 12,
        drawFn: () => {
          ctx.save();
          ctx.fillStyle = 'rgba(29,34,51,0.16)';
          ctx.beginPath();
          ctx.ellipse(tb.x, tb.y + 10, tb.radius * 0.95, tb.radius * 0.55, 0, 0, Math.PI * 2);
          ctx.fill();
          // Pedestal leg
          ctx.fillStyle = '#475569';
          ctx.fillRect(tb.x - 4, tb.y - 6, 8, 16);
          // Round cream marble tabletop
          ctx.fillStyle = '#FFFBF2';
          ctx.strokeStyle = '#1D2233';
          ctx.lineWidth = 2.5;
          ctx.beginPath();
          ctx.ellipse(tb.x, tb.y - 6, tb.radius, tb.radius * 0.65, 0, 0, Math.PI * 2);
          ctx.fill();
          ctx.stroke();
          // Brass rim
          ctx.strokeStyle = '#D9A441';
          ctx.lineWidth = 1.5;
          ctx.beginPath();
          ctx.ellipse(tb.x, tb.y - 6, tb.radius - 4, tb.radius * 0.5, 0, 0, Math.PI * 2);
          ctx.stroke();
          drawCoffeeCupProp(ctx, tb.x - 8, tb.y - 7, tNow);
          ctx.restore();
        },
      });
    }

    // Static Props
    for (const pr of fl.props) {
      if (!isPointVisibleOnFloor(fl, pr.x, pr.y)) continue;
      drawList.push({
        sortY: pr.y,
        drawFn: () => {
          const imgKey =
            pr.kind === 'planter'
              ? 'mall_planter'
              : pr.kind === 'bench'
              ? 'mall_bench'
              : pr.kind === 'rack'
              ? 'clothing_rack'
              : 'security_desk';
          ctx.fillStyle = 'rgba(29,34,51,0.14)';
          ctx.beginPath();
          ctx.ellipse(pr.x, pr.y - 2, pr.colW * 0.56, pr.colH * 0.36, 0, 0, Math.PI * 2);
          ctx.fill();
          drawAsset(
            ctx,
            assets[imgKey],
            pr.x - pr.drawW / 2,
            pr.y - pr.drawH + 8,
            pr.drawW,
            pr.drawH,
            (c2) => {
              c2.fillStyle = '#D9A441';
              c2.fillRect(pr.x - pr.colW / 2, pr.y - pr.colH, pr.colW, pr.colH);
            },
          );
        },
      });
    }

    // Fitting Room Booths
    const bW = getConfig('assetFittingRoomWidth');
    const bH = getConfig('assetFittingRoomHeight');
    for (const b of fl.fittingRooms) {
      if (!isPointVisibleOnFloor(fl, b.x, b.y)) continue;
      drawList.push({
        sortY: b.y,
        drawFn: () => {
          ctx.fillStyle = 'rgba(29,34,51,0.16)';
          ctx.beginPath();
          ctx.ellipse(b.x, b.y - 2, 38, 15, 0, 0, Math.PI * 2);
          ctx.fill();
          renderers.fittingRoom.draw(
            ctx,
            pa.booth,
            b.x - bW / 2,
            b.y - bH + 10,
            bW,
            bH,
            assets,
          );
          if (
            gameStateRef.current.status === 'PLAYING' &&
            !p.carriedFake &&
            !allSwapped
          ) {
            ctx.save();
            ctx.font = `800 11px ${THEME.displayFont}`;
            ctx.textAlign = 'center';
            const ty = b.y - bH + 2 + Math.sin(tNow * 5) * 3;
            ctx.fillStyle = '#18A999';
            ctx.strokeStyle = '#1D2233';
            ctx.lineWidth = 3;
            ctx.strokeText('SKETCH', b.x, ty);
            ctx.fillText('SKETCH', b.x, ty);
            ctx.restore();
          }
        },
      });
    }

    // VIP Display Cases (hidden inside unentered rooms!)
    const dcW = getConfig('assetDisplayCaseWidth');
    const dcH = getConfig('assetDisplayCaseHeight');
    for (const vc of fl.displayCases) {
      if (!isPointVisibleOnFloor(fl, vc.x, vc.y)) continue;
      drawList.push({
        sortY: vc.y,
        drawFn: () => {
          ctx.fillStyle = 'rgba(29,34,51,0.18)';
          ctx.beginPath();
          ctx.ellipse(vc.x, vc.y - 2, 42, 16, 0, 0, Math.PI * 2);
          ctx.fill();
          renderers.displayCase.draw(
            ctx,
            pa.caseAnim,
            vc.x - dcW / 2,
            vc.y - dcH + 10,
            dcW,
            dcH,
            assets,
          );

          const bob = Math.sin(tNow * 3.5 + vc.x) * 3;
          const swappedArt = swappedRef.current[vc.itemId];
          const fakeImg = swappedImgsRef.current[vc.itemId];
          if (
            swappedArt &&
            fakeImg &&
            fakeImg.complete &&
            fakeImg.naturalWidth > 0
          ) {
            ctx.save();
            ctx.fillStyle = 'rgba(255,255,255,0.88)';
            ctx.beginPath();
            ctx.roundRect(vc.x - 28, vc.y - 98 + bob, 56, 44, 8);
            ctx.fill();
            ctx.drawImage(fakeImg, vc.x - 26, vc.y - 96 + bob, 52, 40);
            ctx.restore();
            ctx.fillStyle = '#22C55E';
            ctx.strokeStyle = '#1D2233';
            ctx.lineWidth = 2.5;
            ctx.beginPath();
            ctx.arc(vc.x + 28, vc.y - 104, 11, 0, Math.PI * 2);
            ctx.fill();
            ctx.stroke();
            ctx.fillStyle = '#FFFFFF';
            ctx.font = 'bold 12px sans-serif';
            ctx.textAlign = 'center';
            ctx.fillText('✓', vc.x + 28, vc.y - 100);
          } else {
            const itemRenderer =
              vc.itemId === 'sneaker'
                ? renderers.sneaker
                : vc.itemId === 'handbag'
                ? renderers.handbag
                : renderers.watch;
            const itemAnim =
              vc.itemId === 'sneaker'
                ? pa.sneaker
                : vc.itemId === 'handbag'
                ? pa.handbag
                : pa.watch;
            itemRenderer.draw(
              ctx,
              itemAnim,
              vc.x - 25,
              vc.y - 102 + bob,
              50,
              50,
              assets,
            );
          }
        },
      });
    }

    // Decoy Balls
    for (const d of decoysRef.current) {
      if (d.floor !== activeFloorId) continue;
      if (!isPointVisibleOnFloor(fl, d.x, d.y)) continue;
      drawList.push({
        sortY: d.y,
        drawFn: () => {
          ctx.save();
          ctx.fillStyle = '#18A999';
          ctx.strokeStyle = '#1D2233';
          ctx.lineWidth = 3;
          ctx.beginPath();
          ctx.arc(d.x, d.y - 6 + Math.sin(tNow * 14) * 3, 9, 0, Math.PI * 2);
          ctx.fill();
          ctx.stroke();
          ctx.restore();
        },
      });
    }

    // Living AI Shoppers with natural scale, gait bob, and real mall activity props!
    const baseShopperH = getConfig('assetShopperHeight');
    for (const s of shoppersRef.current) {
      if (s.floor !== activeFloorId) continue;
      if (
        s.x < camX - 80 ||
        s.x > camX + canvasWidth + 80 ||
        s.y < camY - 100 ||
        s.y > camY + canvasHeight + 60
      ) {
        continue;
      }
      if (!isPointVisibleOnFloor(fl, s.x, s.y)) continue;

      drawList.push({
        sortY: s.y,
        drawFn: () => {
          const sr =
            s.archetype === 'trendy'
              ? renderers.shopperTrendy
              : s.archetype === 'casual'
              ? renderers.shopperCasual
              : renderers.shopperPosh;
          const moving = Math.hypot(s.vx, s.vy) > 12;
          const isSeated = !moving && s.activity === 'coffee';
          const sH = baseShopperH * s.scale * (isSeated ? 0.88 : 1);
          const sW = 56 * s.scale;
          const bob = moving ? Math.abs(Math.sin(s.gaitPhase)) * -3.5 : 0;
          const leanX = !moving && s.activity === 'browse' ? Math.sin(tNow * 2.4 + s.id) * 2.5 : 0;

          // Contact shadow
          ctx.fillStyle = 'rgba(29,34,51,0.18)';
          ctx.beginPath();
          ctx.ellipse(s.x, s.y - 2, 16 * s.scale, 7, 0, 0, Math.PI * 2);
          ctx.fill();

          sr.draw(
            ctx,
            s.anim,
            s.x - sW / 2 + leanX,
            s.y - sH + bob + (isSeated ? 6 : 0),
            sW,
            sH,
            assets,
          );

          // Procedural mall activity props!
          if (s.panicTimer > 0) {
            drawActivityBubble(ctx, s.x, s.y - sH - 12, 'panic', tNow);
          } else if (moving && s.bagColor) {
            const side = s.dir.includes('w') ? -1 : 1;
            drawShoppingBagProp(
              ctx,
              s.x + side * 16 * s.scale,
              s.y - 16 * s.scale + bob,
              s.bagColor,
              Math.sin(s.gaitPhase) * 0.25,
              s.scale,
            );
          } else if (!moving) {
            if (s.activity === 'phone') {
              drawPhoneProp(ctx, s.x + 12, s.y - 34 * s.scale, tNow, false);
              drawActivityBubble(ctx, s.x, s.y - sH - 12, 'phone', tNow);
            } else if (s.activity === 'selfie') {
              drawPhoneProp(ctx, s.x + 16, s.y - 46 * s.scale, tNow, true);
              drawActivityBubble(ctx, s.x, s.y - sH - 12, 'selfie', tNow);
              // Camera flash pop!
              if (s.selfieFlashTimer > 0) {
                const fa = s.selfieFlashTimer / 0.28;
                ctx.save();
                ctx.globalAlpha = fa * 0.85;
                ctx.fillStyle = '#FFFFFF';
                ctx.beginPath();
                ctx.arc(s.x + 16, s.y - 48 * s.scale, 18 + (1 - fa) * 26, 0, Math.PI * 2);
                ctx.fill();
                ctx.restore();
              }
            } else if (s.activity === 'coffee') {
              drawCoffeeCupProp(ctx, s.x + 14, s.y - 26 * s.scale, tNow);
              drawActivityBubble(ctx, s.x, s.y - sH - 8, 'coffee', tNow);
            } else if (s.activity === 'browse') {
              drawActivityBubble(ctx, s.x, s.y - sH - 12, 'browse', tNow);
            } else if (s.activity === 'admire') {
              drawActivityBubble(ctx, s.x, s.y - sH - 12, 'admire', tNow);
            }
          }
        },
      });
    }

    // Mall Security Officers (completely hidden inside unentered rooms!)
    const cH = getConfig('assetCopHeight');
    for (const c of copsRef.current) {
      if (c.floor !== activeFloorId) continue;
      if (!isPointVisibleOnFloor(fl, c.x, c.y)) continue;
      drawList.push({
        sortY: c.y,
        drawFn: () => {
          const cr = c.isCaptain ? renderers.captainCop : renderers.patrolCop;
          ctx.fillStyle = 'rgba(29,34,51,0.22)';
          ctx.beginPath();
          ctx.ellipse(c.x, c.y - 2, 22, 9, 0, 0, Math.PI * 2);
          ctx.fill();
          cr.draw(ctx, c.anim, c.x - 36, c.y - cH, 72, cH, assets);

          if (c.state === 'ALERT' || c.state === 'SUSPICIOUS' || c.awareness > 0.1) {
            ctx.save();
            const badgeY = c.y - cH - 14;
            ctx.fillStyle =
              c.state === 'ALERT'
                ? '#E63946'
                : c.state === 'SUSPICIOUS'
                ? '#F59E0B'
                : '#FFFFFF';
            ctx.strokeStyle = '#1D2233';
            ctx.lineWidth = 3;
            ctx.beginPath();
            ctx.arc(c.x, badgeY, 13, 0, Math.PI * 2);
            ctx.fill();
            ctx.stroke();

            if (c.state !== 'ALERT' && c.awareness > 0) {
              ctx.beginPath();
              ctx.arc(
                c.x,
                badgeY,
                16,
                -Math.PI / 2,
                -Math.PI / 2 + Math.PI * 2 * c.awareness,
              );
              ctx.strokeStyle = c.awareness > 0.65 ? '#E63946' : '#F59E0B';
              ctx.lineWidth = 3.5;
              ctx.stroke();
            }

            ctx.fillStyle = c.state === 'ALERT' ? '#FFFFFF' : '#1D2233';
            ctx.font = `900 16px ${THEME.displayFont}`;
            ctx.textAlign = 'center';
            ctx.textBaseline = 'middle';
            ctx.fillText(c.state === 'ALERT' ? '!' : '?', c.x, badgeY + 1);
            ctx.restore();
          }
        },
      });
    }

    // Player Bootlegger (with contextual NPC mimicry & matching props!)
    if (gameStateRef.current.status !== 'START') {
      const pH = getConfig('assetPlayerHeight');
      drawList.push({
        sortY: p.y,
        drawFn: () => {
          const wellBlended = p.blended && p.blendQuality >= 0.78;
          // Diegetic camouflage ring!
          if (p.blended) {
            ctx.save();
            ctx.beginPath();
            ctx.ellipse(p.x, p.y - 2, 28 + pulse * 4, 13 + pulse * 2, 0, 0, Math.PI * 2);
            ctx.fillStyle = wellBlended
              ? 'rgba(34, 197, 94, 0.25)'
              : 'rgba(245, 158, 11, 0.22)';
            ctx.fill();
            ctx.strokeStyle = wellBlended ? '#22C55E' : '#F59E0B';
            ctx.lineWidth = 3;
            if (!wellBlended) ctx.setLineDash([6, 4]);
            ctx.stroke();
            ctx.restore();
          }

          ctx.fillStyle = 'rgba(29,34,51,0.24)';
          ctx.beginPath();
          ctx.ellipse(p.x, p.y - 2, 18, 8, 0, 0, Math.PI * 2);
          ctx.fill();

          const moving = Math.hypot(p.vx, p.vy) > 14;
          const isSeated = p.blended && !moving && p.blendMode === 'coffee';
          const bob = moving ? Math.abs(Math.sin(p.gaitPhase)) * -3.5 : 0;
          const leanX =
            p.blended && !moving && p.blendMode === 'browse'
              ? Math.sin(tNow * 2.5) * 2.5
              : 0;
          const blink = p.immunityTimer > 0 && Math.floor(tNow * 14) % 2 === 0;

          ctx.save();
          if (blink) ctx.globalAlpha = 0.45;
          else if (wellBlended) ctx.globalAlpha = 0.88; // subtle crowd contrast melt!
          const sx = 1 + p.squash * 0.24;
          const sy = (1 - p.squash * 0.18) * (isSeated ? 0.88 : 1);
          ctx.translate(p.x + leanX, p.y + bob + (isSeated ? 6 : 0));
          ctx.scale(sx, sy);
          renderers.player.draw(ctx, p.anim, -30, -pH, 60, pH, assets);
          ctx.restore();

          // Player Contextual NPC Props!
          if (p.blended) {
            if (p.blendMode === 'stroll') {
              const side = p.dir.includes('w') ? -1 : 1;
              drawShoppingBagProp(
                ctx,
                p.x + side * 17,
                p.y - 16 + bob,
                p.bagColor,
                Math.sin(p.gaitPhase) * 0.24,
                1.04,
              );
            } else if (p.blendMode === 'coffee') {
              drawCoffeeCupProp(ctx, p.x + 15, p.y - 26, tNow);
            } else if (p.blendMode === 'phone') {
              drawPhoneProp(ctx, p.x + 13, p.y - 34, tNow, false);
            } else if (p.blendMode === 'selfie') {
              drawPhoneProp(ctx, p.x + 16, p.y - 46, tNow, true);
            }

            // Sleek diegetic blend status pill floating above player
            const pillText = `BLENDED: ${BLEND_MODE_LABEL[p.blendMode]}`;
            ctx.save();
            ctx.font = `900 10px ${THEME.displayFont}`;
            const tw = ctx.measureText(pillText).width + 14;
            const py = p.y - pH - 22;
            ctx.fillStyle = wellBlended ? '#16A34A' : '#D97706';
            ctx.strokeStyle = '#1D2233';
            ctx.lineWidth = 2;
            ctx.beginPath();
            ctx.roundRect(p.x - tw / 2, py - 9, tw, 18, 9);
            ctx.fill();
            ctx.stroke();
            ctx.fillStyle = '#FFFFFF';
            ctx.textAlign = 'center';
            ctx.textBaseline = 'middle';
            ctx.fillText(pillText, p.x, py + 0.5);
            ctx.restore();
          }

          // Miniature carried fake preview beside player shoulder
          if (p.carriedFake) {
            const img = swappedImgsRef.current[p.carriedFake.itemId];
            ctx.save();
            const px = p.x + 24;
            const py = p.y - pH + 6;
            ctx.fillStyle = '#FFFBF2';
            ctx.strokeStyle = '#1D2233';
            ctx.lineWidth = 2.5;
            ctx.beginPath();
            ctx.roundRect(px - 15, py - 13, 30, 24, 7);
            ctx.fill();
            ctx.stroke();
            if (img && img.complete && img.naturalWidth > 0) {
              ctx.drawImage(img, px - 13, py - 11, 26, 20);
            }
            ctx.restore();
          }
        },
      });
    }

    drawList.sort((a, b) => a.sortY - b.sortY);
    for (const item of drawList) item.drawFn();

    // 7. Particles & Comic Popups (hidden inside unentered rooms!)
    for (const pt of particlesRef.current) {
      if (pt.floor !== activeFloorId) continue;
      if (!isPointVisibleOnFloor(fl, pt.x, pt.y)) continue;
      const a = Math.max(0, Math.min(1, pt.life / pt.maxLife));
      ctx.save();
      ctx.globalAlpha = a;
      if (pt.text) {
        ctx.font = `900 ${pt.size}px ${THEME.displayFont}`;
        ctx.textAlign = 'center';
        ctx.strokeStyle = '#1D2233';
        ctx.lineWidth = 4;
        ctx.strokeText(pt.text, pt.x, pt.y);
        ctx.fillStyle = pt.color;
        ctx.fillText(pt.text, pt.x, pt.y);
      } else {
        ctx.fillStyle = pt.color;
        ctx.beginPath();
        ctx.arc(pt.x, pt.y, Math.max(0, pt.size), 0, Math.PI * 2);
        ctx.fill();
      }
      ctx.restore();
    }

    // 8. ROOM FOG-OF-WAR / CUTAWAY ARCHITECTURAL ROOFS!
    for (const rm of fl.rooms) {
      const alpha = roomAlphasRef.current[rm.id] ?? 0.98;
      if (alpha <= 0.02) continue;
      const b = rm.bounds;
      ctx.save();
      ctx.globalAlpha = alpha;
      // Stylized architectural matte roof panel
      ctx.fillStyle = rm.roofTint;
      ctx.beginPath();
      ctx.roundRect(b.x, b.y, b.w, b.h, 8);
      ctx.fill();

      // Subtle architectural roof grid / skylight panel pattern
      ctx.strokeStyle = 'rgba(29,34,51,0.09)';
      ctx.lineWidth = 2;
      for (let gx = b.x + 80; gx < b.x + b.w; gx += 80) {
        ctx.beginPath();
        ctx.moveTo(gx, b.y);
        ctx.lineTo(gx, b.y + b.h);
        ctx.stroke();
      }
      for (let gy = b.y + 80; gy < b.y + b.h; gy += 80) {
        ctx.beginPath();
        ctx.moveTo(b.x, gy);
        ctx.lineTo(b.x + b.w, gy);
        ctx.stroke();
      }

      // Accent border frame on roof
      ctx.strokeStyle = rm.accent;
      ctx.lineWidth = 5;
      ctx.strokeRect(b.x + 4, b.y + 4, b.w - 8, b.h - 8);

      // Bold architectural store sign badge centered on roof
      const cx = b.x + b.w / 2;
      const cy = b.y + b.h / 2;
      ctx.fillStyle = '#FFFBF2';
      ctx.strokeStyle = '#1D2233';
      ctx.lineWidth = 3.5;
      ctx.beginPath();
      ctx.roundRect(cx - 122, cy - 30, 244, 60, 16);
      ctx.fill();
      ctx.stroke();

      ctx.font = `900 20px ${THEME.displayFont}`;
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillStyle = rm.accent;
      ctx.fillText(rm.name, cx, cy - 6);

      ctx.font = `800 11px ${THEME.bodyFont}`;
      ctx.fillStyle = '#4A5568';
      ctx.fillText(
        alpha < 0.7 ? 'PEEKING INSIDE...' : rm.subtitle.toUpperCase(),
        cx,
        cy + 15,
      );
      ctx.restore();
    }

    // 9. Solid Architectural Walls (drawn ON TOP of floors & roofs for crisp 3/4 separation!)
    for (const w of fl.walls) {
      ctx.save();
      // Drop shadow edge
      ctx.fillStyle = 'rgba(29,34,51,0.22)';
      ctx.fillRect(w.x, w.y + 8, w.w, w.h);
      // Dark architectural wall side/face
      ctx.fillStyle = '#2F364E';
      ctx.fillRect(w.x, w.y, w.w, w.h);
      // Elevated top wall cap with warm cream/brass trim
      ctx.fillStyle = '#475070';
      ctx.fillRect(w.x + 2, w.y - 6, Math.max(0, w.w - 4), Math.max(0, w.h - 4));
      ctx.strokeStyle = '#D9A441';
      ctx.lineWidth = 2;
      ctx.strokeRect(w.x + 3, w.y - 5, Math.max(0, w.w - 6), Math.max(0, w.h - 6));
      ctx.strokeStyle = THEME.ink;
      ctx.lineWidth = 2.5;
      ctx.strokeRect(w.x, w.y - 6, w.w, w.h + 6);
      ctx.restore();
    }

    ctx.restore(); // End world camera transform

    // 10. Off-Screen Directional Objective Arrow (with Cross-Floor Escalator Routing!)
    if (gameStateRef.current.status === 'PLAYING') {
      let targetFloor: FloorId = p.floor;
      let targetX = 0;
      let targetY = 0;
      let color = '#18A999';
      let label = 'SKETCH';
      let hasTarget = false;

      if (allSwapped) {
        targetFloor = world.exitLocation.floor;
        targetX = world.exitLocation.x;
        targetY = world.exitLocation.y;
        color = '#22C55E';
        label = 'EXIT';
        hasTarget = true;
      } else if (p.carriedFake) {
        const loc = world.targetLocations[p.carriedFake.itemId];
        targetFloor = loc.floor;
        targetX = loc.x;
        targetY = loc.y;
        color = '#F26444';
        label = 'SWAP';
        hasTarget = true;
      } else {
        // Point to nearest Fitting Room on current floor!
        let bestB = fl.fittingRooms[0];
        let bestD = Infinity;
        for (const b of fl.fittingRooms) {
          const d = Math.hypot(b.x - p.x, b.y - p.y);
          if (d < bestD) {
            bestD = d;
            bestB = b;
          }
        }
        if (bestB) {
          targetFloor = p.floor;
          targetX = bestB.x;
          targetY = bestB.y - 30;
          color = '#18A999';
          label = 'SKETCH';
          hasTarget = true;
        }
      }

      if (hasTarget) {
        // If target is on the OTHER floor -> route to nearest Escalator with ▲ 2F / ▼ 1F tag!
        if (targetFloor !== p.floor) {
          let bestEsc = fl.escalators[0];
          let bestD = Infinity;
          for (const esc of fl.escalators) {
            const d = Math.hypot(esc.x - p.x, esc.y - p.y);
            if (d < bestD) {
              bestD = d;
              bestEsc = esc;
            }
          }
          targetX = bestEsc.x;
          targetY = bestEsc.y;
          label = targetFloor === 1 ? '▲ 2F' : '▼ 1F';
          color = targetFloor === 1 ? '#18A999' : '#2D5FD1';
        }

        const sx = targetX - camX;
        const sy = targetY - camY;
        const offScreen =
          sx < 40 || sx > canvasWidth - 40 || sy < 52 || sy > canvasHeight - 40;
        if (offScreen) {
          const ang = Math.atan2(sy - canvasHeight / 2, sx - canvasWidth / 2);
          const padX = canvasWidth / 2 - 64;
          const padY = canvasHeight / 2 - 64;
          const ax =
            canvasWidth / 2 +
            Math.max(-padX, Math.min(padX, Math.cos(ang) * 900));
          const ay =
            canvasHeight / 2 +
            Math.max(-padY, Math.min(padY, Math.sin(ang) * 900));
          ctx.save();
          ctx.translate(ax, ay);
          ctx.save();
          ctx.rotate(ang);
          ctx.fillStyle = color;
          ctx.strokeStyle = '#1D2233';
          ctx.lineWidth = 3;
          ctx.beginPath();
          ctx.moveTo(22, 0);
          ctx.lineTo(-14, -14);
          ctx.lineTo(-8, 0);
          ctx.lineTo(-14, 14);
          ctx.closePath();
          ctx.fill();
          ctx.stroke();
          ctx.restore();
          ctx.font = `900 11px ${THEME.displayFont}`;
          ctx.textAlign = 'center';
          ctx.strokeStyle = '#1D2233';
          ctx.lineWidth = 3.5;
          ctx.strokeText(label, 0, -20);
          ctx.fillStyle = '#FFFFFF';
          ctx.fillText(label, 0, -20);
          ctx.restore();
        }
      }

      // Floor Switch Fade Curtain
      const ft = floorTransRef.current;
      if (ft.timer > 0) {
        const half = ft.duration * 0.5;
        const fAlpha =
          ft.timer > half ? 1 - (ft.timer - half) / half : ft.timer / half;
        ctx.save();
        ctx.fillStyle = `rgba(29, 34, 51, ${Math.min(1, fAlpha * 1.15)})`;
        ctx.fillRect(0, 0, canvasWidth, canvasHeight);
        ctx.restore();
      }

      // Floor Announcement Floating Banner
      if (ft.badgeTimer > 0) {
        const ba = Math.min(1, ft.badgeTimer * 1.5);
        ctx.save();
        ctx.globalAlpha = ba;
        const bw = 210;
        ctx.fillStyle = p.floor === 0 ? '#18A999' : '#2D5FD1';
        ctx.strokeStyle = '#1D2233';
        ctx.lineWidth = 3.5;
        ctx.beginPath();
        ctx.roundRect(canvasWidth / 2 - bw / 2, 18, bw, 36, 18);
        ctx.fill();
        ctx.stroke();
        ctx.font = `900 14px ${THEME.displayFont}`;
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.fillStyle = '#FFFFFF';
        ctx.fillText(ft.badgeText, canvasWidth / 2, 36);
        ctx.restore();
      }

      // Alert Crimson Vignette
      if (copsRef.current.some((c) => c.floor === p.floor && c.state === 'ALERT')) {
        ctx.save();
        ctx.strokeStyle = `rgba(230, 57, 70, ${0.3 + 0.25 * Math.sin(tNow * 12)})`;
        ctx.lineWidth = 24;
        ctx.strokeRect(0, 0, canvasWidth, canvasHeight);
        ctx.restore();
      }
    }

    // 11. Smart Floor-Aware Radar Minimap (Desktop !showTouchControls ONLY -> 0 overlap!)
    if (gameStateRef.current.status === 'PLAYING' && !showTouchControls) {
      const mw = 166;
      const mh = Math.round((fl.height / fl.width) * mw);
      const mx = canvasWidth - mw - 14;
      const my = 14;
      const sx = mw / fl.width;
      const sy = mh / fl.height;

      ctx.save();
      ctx.fillStyle = 'rgba(29, 34, 51, 0.84)';
      ctx.strokeStyle = '#F6C85F';
      ctx.lineWidth = 2.5;
      ctx.beginPath();
      ctx.roundRect(mx, my, mw, mh, 10);
      ctx.fill();
      ctx.stroke();

      // Room outlines (darkened if unrevealed!)
      for (const rm of fl.rooms) {
        const revealed = (roomAlphasRef.current[rm.id] ?? 0.98) < 0.72;
        ctx.fillStyle = revealed
          ? 'rgba(255, 251, 242, 0.22)'
          : 'rgba(148, 163, 184, 0.14)';
        ctx.fillRect(
          mx + rm.bounds.x * sx,
          my + rm.bounds.y * sy,
          rm.bounds.w * sx,
          rm.bounds.h * sy,
        );
        ctx.strokeStyle = rm.accent;
        ctx.lineWidth = 1.2;
        ctx.strokeRect(
          mx + rm.bounds.x * sx,
          my + rm.bounds.y * sy,
          rm.bounds.w * sx,
          rm.bounds.h * sy,
        );
      }

      // Atrium void (2F) or Fountain (1F)
      if (fl.atriumVoid) {
        ctx.strokeStyle = '#9CDCD5';
        ctx.lineWidth = 1.2;
        ctx.strokeRect(
          mx + fl.atriumVoid.x * sx,
          my + fl.atriumVoid.y * sy,
          fl.atriumVoid.w * sx,
          fl.atriumVoid.h * sy,
        );
      } else if (fl.fountain) {
        ctx.fillStyle = '#5AD8C5';
        ctx.beginPath();
        ctx.arc(
          mx + fl.fountain.x * sx,
          my + fl.fountain.y * sy,
          5.5,
          0,
          Math.PI * 2,
        );
        ctx.fill();
      }

      // Escalators
      for (const esc of fl.escalators) {
        ctx.fillStyle = '#F6C85F';
        ctx.fillRect(
          mx + esc.x * sx - 3.5,
          my + esc.y * sy - 5,
          7,
          10,
        );
      }

      // Exit Gate (1F)
      if (fl.exitGate) {
        ctx.fillStyle = allSwapped ? '#22C55E' : '#94A3B8';
        ctx.fillRect(
          mx + fl.exitGate.x * sx - 8,
          my + fl.exitGate.y * sy - 3,
          16,
          6,
        );
      }

      // Fitting rooms
      ctx.fillStyle = '#18A999';
      for (const b of fl.fittingRooms) {
        ctx.fillRect(mx + b.x * sx - 2.5, my + b.y * sy - 2.5, 5, 5);
      }

      // VIP cases on current floor
      for (const vc of fl.displayCases) {
        ctx.fillStyle = swappedRef.current[vc.itemId] ? '#22C55E' : '#F5B82E';
        ctx.beginPath();
        ctx.arc(mx + vc.x * sx, my + vc.y * sy, 3.8, 0, Math.PI * 2);
        ctx.fill();
      }

      // Smart Guard Reveal: ONLY show guards inside visible area (or alerted/close!)
      for (const c of copsRef.current) {
        if (c.floor !== p.floor) continue;
        const vis = isPointVisibleOnFloor(fl, c.x, c.y);
        const closeAlert =
          c.state === 'ALERT' || Math.hypot(c.x - p.x, c.y - p.y) < 165;
        if (!vis && !closeAlert) continue;
        ctx.fillStyle = c.state === 'ALERT' ? '#E63946' : '#60A5FA';
        ctx.beginPath();
        ctx.arc(mx + c.x * sx, my + c.y * sy, 3.2, 0, Math.PI * 2);
        ctx.fill();
      }

      // Player dot
      ctx.fillStyle = '#F26444';
      ctx.strokeStyle = '#FFFFFF';
      ctx.lineWidth = 1.5;
      ctx.beginPath();
      ctx.arc(mx + p.x * sx, my + p.y * sy, 3.8, 0, Math.PI * 2);
      ctx.fill();
      ctx.stroke();

      // Crisp corner floor label badge inside minimap
      ctx.fillStyle = p.floor === 0 ? '#18A999' : '#2D5FD1';
      ctx.beginPath();
      ctx.roundRect(mx + 5, my + 5, 24, 15, 5);
      ctx.fill();
      ctx.fillStyle = '#FFFFFF';
      ctx.font = `900 9px ${THEME.displayFont}`;
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText(fl.label, mx + 17, my + 12.5);
      ctx.restore();
    }
  };

  const updateRef = useRef(update);
  const drawRef = useRef(draw);
  updateRef.current = update;
  drawRef.current = draw;

  const drawCanvasFrame = useCallback(() => {
    const ctx = canvasRef.current?.getContext('2d');
    if (ctx) drawRef.current(ctx);
  }, []);

  useEffect(() => {
    if (!isPageVisible) return;
    stepperRef.current = createFixedStepper(
      getConfig('stepMs'),
      getConfig('maxSubSteps'),
    );
    let raf = 0;
    const loop = (time: number) => {
      stepperRef.current?.(time, (dt) => updateRef.current(dt));
      drawCanvasFrame();
      raf = requestAnimationFrame(loop);
    };
    raf = requestAnimationFrame(loop);
    return () => cancelAnimationFrame(raf);
  }, [assetsReady, drawCanvasFrame, isPageVisible]);

  const isMusicPlaying =
    gameState.status === 'PLAYING' && !isGameMenuOpen && !isHowToPlayOpen;

  return (
    <div
      className="fixed inset-0 overflow-hidden touch-none flex flex-col bg-[#252B3F] text-[#1D2233] select-none"
      style={{fontFamily: THEME.bodyFont}}>
      {!assetsReady && (
        <div className="absolute inset-0 z-50 flex flex-col items-center justify-center bg-[#F4EFE6] text-[#1D2233] gap-3">
          <div
            className="text-3xl font-black text-[#F26444]"
            style={{fontFamily: THEME.displayFont}}>
            BOOTLEG MALL
          </div>
          <div className="text-sm font-extrabold text-[#4A5568]">
            Building two luxury mall floors...
          </div>
        </div>
      )}

      <BackgroundMusic
        url={BACKGROUND_MUSIC_URL}
        isPlaying={isMusicPlaying}
        isMuted={musicMuted}
      />

      {/* COMPACT TOP HUD HEADER (360px portrait safe, Menu exclusively top-right) */}
      {gameState.status === 'PLAYING' && (
        <header className="w-full max-w-full overflow-x-hidden flex flex-wrap items-center justify-between gap-x-1.5 gap-y-1 px-2 sm:px-3 py-1.5 bg-[#FFFBF2] border-b-[3px] border-[#1D2233] z-20 shrink-0 shadow-sm">
          {/* Left Group: Floor Badge + Target Checklist + Score */}
          <div className="flex flex-wrap items-center gap-1 min-w-0">
            <span
              className={`px-1.5 py-0.5 rounded-full border-2 border-[#1D2233] text-[10px] sm:text-xs font-black text-white whitespace-nowrap ${
                hud.floor === 0 ? 'bg-[#18A999]' : 'bg-[#2D5FD1]'
              }`}
              style={{fontFamily: THEME.displayFont}}>
              {hud.floor === 0 ? '1F' : '2F'}
            </span>
            <div className="flex flex-wrap items-center gap-1 min-w-0 px-1.5 py-0.5 rounded-full bg-[#EFE7D6] border-2 border-[#1D2233]">
              {TARGET_ITEMS.map((item) => {
                const done = hud.swappedIds.includes(item.id);
                const carried = hud.carriedItemId === item.id;
                const flTag = item.id === 'sneaker' ? '1F' : '2F';
                return (
                  <span
                    key={item.id}
                    title={`${item.name} (${flTag})`}
                    className={`flex items-center gap-0.5 px-1.5 py-0.5 rounded-full text-[10px] font-black border border-[#1D2233] whitespace-nowrap ${
                      done
                        ? 'bg-[#22C55E] text-white'
                        : carried
                        ? 'bg-[#F26444] text-white'
                        : 'bg-white text-[#1D2233]'
                    }`}>
                    {done ? '✓' : item.shortName[0]}
                    <span className="max-[480px]:hidden">
                      {item.shortName}
                    </span>
                    <span className="max-[640px]:hidden opacity-65 text-[9px]">
                      {flTag}
                    </span>
                  </span>
                );
              })}
            </div>
            <span
              className="px-1.5 py-0.5 rounded-full bg-[#FEF5DC] border-2 border-[#1D2233] text-[10px] sm:text-xs font-black whitespace-nowrap"
              style={{fontFamily: THEME.displayFont}}>
              {hud.score.toLocaleString()}
              <span className="max-[400px]:hidden"> pts</span>
            </span>
          </div>

          {/* Center Group: Timer + Strikes + Blend Pill */}
          <div className="flex flex-wrap items-center gap-1 min-w-0">
            <span
              className={`px-1.5 py-0.5 rounded-full border-2 border-[#1D2233] text-[10px] sm:text-xs font-black whitespace-nowrap ${
                hud.timer <= 30
                  ? 'bg-[#E63946] text-white animate-pulse'
                  : 'bg-[#E4EAF4] text-[#1D2233]'
              }`}
              style={{fontFamily: THEME.displayFont}}>
              {formatTime(hud.timer)}
            </span>
            <div
              className="flex flex-wrap items-center gap-0.5 min-w-0 px-1.5 py-0.5 rounded-full bg-[#F9E3F2] border-2 border-[#1D2233] whitespace-nowrap"
              title="Wrong Arrest Strikes">
              {Array.from({length: hud.maxStrikes}).map((_, i) => (
                <ShieldAlert
                  key={i}
                  size={12}
                  className={
                    i < hud.strikes ? 'text-[#E63946]' : 'text-[#CBD5E1]'
                  }
                />
              ))}
            </div>
            {hud.blended && (
              <span
                className={`px-1.5 py-0.5 rounded-full border border-[#1D2233] text-white text-[10px] font-black whitespace-nowrap max-[400px]:hidden ${
                  hud.blendQuality >= 0.78 ? 'bg-[#16A34A]' : 'bg-[#D97706]'
                }`}>
                {BLEND_MODE_LABEL[hud.blendMode]}
              </span>
            )}
          </div>

          {/* Top-Right Exclusively Reserved for Menu Button */}
          <button
            type="button"
            onClick={() => {
              setIsGameMenuOpen(true);
              gameAudio.playCrispClick();
            }}
            data-testid="menu-button"
            className="shrink-0 flex items-center gap-1 px-2 py-1 rounded-xl border-2 border-[#1D2233] bg-[#F5B82E] hover:bg-[#D9A441] text-[#1D2233] text-xs font-black shadow-[0_2px_0_#1D2233] active:translate-y-0.5"
            style={{fontFamily: THEME.displayFont}}>
            <Menu size={14} strokeWidth={3} />
            <span>Menu</span>
          </button>
        </header>
      )}

      {/* MAIN FULL-VIEWPORT CANVAS */}
      {assetsReady && (
        <div className="flex-1 w-full min-h-0 relative flex items-center justify-center bg-[#252B3F]">
          <canvas
            ref={canvasRef}
            width={canvasWidth}
            height={canvasHeight}
            style={{
              aspectRatio: `${canvasWidth} / ${canvasHeight}`,
              width: `min(100%, calc(100vh * ${canvasWidth} / ${canvasHeight}))`,
            }}
            className="h-auto max-w-full max-h-full block"
          />

          {/* Compact Desktop Context Action Badge */}
          {gameState.status === 'PLAYING' &&
            !showTouchControls &&
            hud.contextHint &&
            !isGameMenuOpen &&
            !activeForgeryItem &&
            !showJailbreak && (
              <div
                className="pointer-events-none absolute top-3 left-1/2 -translate-x-1/2 px-3 py-1 rounded-full bg-[#F26444] text-white border-[3px] border-[#1D2233] text-xs font-black shadow-[0_3px_0_#1D2233]"
                style={{fontFamily: THEME.displayFont}}>
                [E / SPACE] {hud.contextHint}
              </div>
            )}

          {/* Compact Desktop Key Legend (hidden when touch active!) */}
          {gameState.status === 'PLAYING' &&
            !showTouchControls &&
            !isGameMenuOpen &&
            !activeForgeryItem &&
            !showJailbreak && (
              <div className="pointer-events-none absolute bottom-2 left-1/2 -translate-x-1/2 flex items-center gap-2 px-2.5 py-1 rounded-full bg-[#1D2233]/75 text-[#FFFBF2] text-[10px] font-bold">
                <span>[WASD] Move</span>
                <span>•</span>
                <span>[B / SHIFT] NPC Blend Walk</span>
                <span>•</span>
                <span>
                  [E / SPACE] {hud.decoyReady ? 'Act / Decoy' : 'Act'}
                </span>
              </div>
            )}
        </div>
      )}

      {/* DIEGETIC COP INSPECTION POP-UP */}
      {gameState.status === 'PLAYING' && inspectionPopup && !isGameMenuOpen && (
        <InspectionPopup
          art={inspectionPopup.art}
          reactionText={inspectionPopup.reactionText}
          isCaptain={inspectionPopup.isCaptain}
        />
      )}

      {/* TWO-THUMB MOBILE TOUCH CONTROLS (Preserved exact architecture: Stick + 2 Buttons) */}
      {showTouchControls &&
        gameState.status === 'PLAYING' &&
        !isGameMenuOpen &&
        !isHowToPlayOpen &&
        !activeForgeryItem &&
        !showJailbreak && (
          <div className="absolute inset-0 z-30 pointer-events-none">
            <FloatingStick
              touch={touchRef}
              radius={getConfig('stickRadiusPx')}
              axis="xy"
              className="left-8 w-[calc(50%-40px)] max-w-[200px] h-[45%] max-h-[200px] min-h-[120px]"
              style={{bottom: 'calc(28px + env(safe-area-inset-bottom, 0px))'}}
            />
            <div
              className="absolute right-8 flex flex-wrap justify-end items-end gap-3 max-w-[calc(50%-40px)]"
              style={{bottom: 'calc(28px + env(safe-area-inset-bottom, 0px))'}}>
              <TapButton
                touch={touchRef}
                name="blend"
                className={`w-14 h-14 sm:w-16 sm:h-16 rounded-full border-[3px] border-[#1D2233] text-[11px] font-black shadow-[0_3px_0_#1D2233] flex flex-col items-center justify-center shrink-0 leading-tight ${
                  hud.blended
                    ? 'bg-[#22C55E] text-white'
                    : 'bg-[#FFFBF2] text-[#1D2233]'
                }`}>
                <span>{hud.blended ? 'NPC' : 'BLEND'}</span>
              </TapButton>
              <TapButton
                touch={touchRef}
                name="action"
                className="w-16 h-16 sm:w-20 sm:h-20 rounded-full border-[3px] border-[#1D2233] bg-[#F26444] text-white text-xs font-black shadow-[0_4px_0_#1D2233] flex flex-col items-center justify-center text-center leading-tight px-1 shrink-0">
                <span>
                  {hud.contextHint
                    ? hud.contextHint.replace('!', '')
                    : hud.decoyReady
                    ? 'DECOY'
                    : 'ACT'}
                </span>
              </TapButton>
            </div>
          </div>
        )}

      {/* START TITLE SCREEN */}
      {gameState.status === 'START' && !autoStartPending && assetsReady && (
        <MenuOverlay
          tone="neutral"
          zIndex={40}
          backdropClassName="bg-[#1D2233]/45">
          <div
            className="w-full max-w-md max-h-[calc(100dvh-16px)] overflow-y-auto flex flex-col items-center rounded-3xl border-[4px] border-[#1D2233] bg-[#FFFBF2] shadow-[0_10px_0_#1D2233] p-5 [@media(max-height:450px)]:p-3 gap-3 [@media(max-height:450px)]:gap-1.5 text-[#1D2233]"
            style={{fontFamily: THEME.bodyFont}}>
            <div className="flex flex-col items-center text-center">
              <span
                className="px-3 py-0.5 rounded-full bg-[#18A999] text-white text-[11px] font-black tracking-wide border-2 border-[#1D2233] [@media(max-height:450px)]:hidden"
                style={{fontFamily: THEME.displayFont}}>
                2-FLOOR STEALTH HEIST
              </span>
              <h1
                className="text-3xl sm:text-4xl [@media(max-height:450px)]:text-2xl font-black leading-tight text-[#F26444] tracking-tight"
                style={{
                  fontFamily: THEME.displayFont,
                  WebkitTextStroke: '1.5px #1D2233',
                  textShadow: '0 3px 0 #1D2233',
                }}>
                BOOTLEG MALL
              </h1>
              <p className="text-sm font-extrabold text-[#4A5568] line-clamp-2">
                Sneak across 2 luxury floors, blend in like a real shopper, sketch terrible fakes, and outsmart scooter cops!
              </p>
            </div>

            <div className="w-full grid grid-cols-1 [@media(max-height:450px)]:grid-cols-2 gap-2">
              <button
                type="button"
                autoFocus
                onClick={initGame}
                data-testid="start-button"
                className="w-full min-h-[48px] rounded-2xl border-[3px] border-[#1D2233] bg-[#F26444] hover:bg-[#C94429] text-white font-black text-lg shadow-[0_4px_0_#1D2233] active:translate-y-0.5 flex items-center justify-center gap-2 transition-colors"
                style={{fontFamily: THEME.displayFont}}>
                <Play size={22} fill="currentColor" />
                START HEIST
              </button>
              <button
                type="button"
                onClick={() => {
                  setIsHowToPlayOpen(true);
                  gameAudio.playCrispClick();
                }}
                className="w-full min-h-[48px] rounded-2xl border-[3px] border-[#1D2233] bg-[#EFE7D6] hover:bg-[#F5B82E] text-[#1D2233] font-black text-sm shadow-[0_3px_0_#1D2233] active:translate-y-0.5 flex items-center justify-center gap-1.5 transition-colors"
                style={{fontFamily: THEME.displayFont}}>
                <HelpCircle size={18} />
                How to Play
              </button>
            </div>

            <div className="w-full flex items-center justify-center gap-2 text-xs font-extrabold text-[#4A5568] [@media(max-height:450px)]:hidden">
              <Sparkles size={14} className="text-[#D9A441]" />
              <span>Best Prestige Score: {bestScore.toLocaleString()}</span>
            </div>
          </div>
        </MenuOverlay>
      )}

      {/* GAME MENU / PAUSE OVERLAY */}
      {isGameMenuOpen && gameState.status === 'PLAYING' && (
        <MenuOverlay
          tone="neutral"
          zIndex={45}
          backdropClassName="bg-[#1D2233]/80">
          <div
            className="w-full max-w-md max-h-[calc(100dvh-16px)] overflow-y-auto flex flex-col items-center rounded-2xl border-[4px] border-[#1D2233] bg-[#FFFBF2] shadow-[0_8px_0_#1D2233] p-5 [@media(max-height:450px)]:p-3 gap-3 [@media(max-height:450px)]:gap-1.5 text-[#1D2233]"
            style={{fontFamily: THEME.bodyFont}}>
            <h2
              className="text-3xl sm:text-4xl [@media(max-height:450px)]:text-2xl font-black leading-tight text-[#1D2233]"
              style={{fontFamily: THEME.displayFont}}>
              Game Menu
            </h2>

            <button
              type="button"
              autoFocus
              onClick={() => {
                setIsGameMenuOpen(false);
                gameAudio.playCrispClick();
              }}
              className="w-full min-h-[48px] rounded-xl border-[3px] border-[#1D2233] bg-[#22C55E] hover:bg-[#16A34A] text-white font-black text-lg shadow-[0_4px_0_#1D2233] active:translate-y-0.5 flex items-center justify-center gap-2"
              style={{fontFamily: THEME.displayFont}}>
              <Play size={20} fill="currentColor" />
              Resume
            </button>

            <div className="w-full grid grid-cols-2 gap-2 [@media(max-height:450px)]:gap-1.5">
              <button
                type="button"
                onClick={() => {
                  const next = gameAudio.toggleMute();
                  setSfxMuted(next);
                }}
                className="min-h-[48px] px-3 py-2 rounded-xl border-2 border-[#1D2233] bg-[#EFE7D6] hover:bg-[#F5B82E] font-extrabold text-sm flex items-center justify-center gap-1.5">
                {sfxMuted ? <VolumeX size={16} /> : <Volume2 size={16} />}
                SFX: {sfxMuted ? 'Off' : 'On'}
              </button>
              <button
                type="button"
                onClick={() => setMusicMuted((m) => !m)}
                className="min-h-[48px] px-3 py-2 rounded-xl border-2 border-[#1D2233] bg-[#EFE7D6] hover:bg-[#F5B82E] font-extrabold text-sm flex items-center justify-center gap-1.5">
                {musicMuted ? <VolumeX size={16} /> : <Volume2 size={16} />}
                Music: {musicMuted ? 'Off' : 'On'}
              </button>
              <button
                type="button"
                onClick={() => setAssistOn((v) => !v)}
                className={`min-h-[48px] px-3 py-2 rounded-xl border-2 border-[#1D2233] font-extrabold text-sm flex items-center justify-center gap-1.5 ${
                  assistOn
                    ? 'bg-[#18A999] text-white'
                    : 'bg-[#EFE7D6] text-[#1D2233]'
                }`}>
                <Check
                  size={16}
                  className={assistOn ? 'opacity-100' : 'opacity-30'}
                />
                Assist: {assistOn ? 'On' : 'Off'}
              </button>
              <button
                type="button"
                onClick={() => setIsHowToPlayOpen(true)}
                className="min-h-[48px] px-3 py-2 rounded-xl border-2 border-[#1D2233] bg-[#E4EAF4] hover:bg-[#CBD5E1] font-extrabold text-sm flex items-center justify-center gap-1.5">
                <HelpCircle size={16} />
                How to Play
              </button>
              <button
                type="button"
                onClick={() => {
                  setIsGameMenuOpen(false);
                  startRun(
                    gameStateRef.current.level,
                    levelStartScoreRef.current,
                  );
                }}
                className="min-h-[48px] px-3 py-2 rounded-xl border-2 border-[#1D2233] bg-[#FEF5DC] hover:bg-[#F5B82E] font-extrabold text-sm flex items-center justify-center gap-1.5">
                <RotateCw size={16} />
                Try Level Again
              </button>
              <button
                type="button"
                onClick={quitToMenu}
                className="min-h-[48px] px-3 py-2 rounded-xl border-2 border-[#1D2233] bg-[#F9E3F2] hover:bg-[#F26444] hover:text-white font-extrabold text-sm flex items-center justify-center gap-1.5">
                <X size={16} />
                Quit to Menu
              </button>
            </div>
          </div>
        </MenuOverlay>
      )}

      {/* HOW TO PLAY MODAL */}
      {isHowToPlayOpen && (
        <MenuOverlay
          tone="neutral"
          zIndex={60}
          backdropClassName="bg-[#1D2233]/90">
          <div
            className="w-full max-w-md max-h-[calc(100dvh-16px)] overflow-y-auto flex flex-col items-center rounded-2xl border-[4px] border-[#1D2233] bg-[#FFFBF2] shadow-[0_8px_0_#1D2233] p-5 [@media(max-height:450px)]:p-3 gap-2.5 text-[#1D2233]"
            style={{fontFamily: THEME.bodyFont}}>
            <h2
              className="text-2xl font-black text-[#F26444]"
              style={{fontFamily: THEME.displayFont}}>
              How to Play
            </h2>
            <div className="w-full space-y-2 text-xs font-bold text-[#1D2233] bg-[#EFE7D6] p-3 rounded-xl border-2 border-[#1D2233]">
              <p>
                <strong>1. Explore 2 Floors:</strong> Rooms stay hidden until
                you walk through their doorway (stand close to peek!). Ride the
                glowing <strong>Escalators (▲ 2F / ▼ 1F)</strong> in the atrium.
              </p>
              <p>
                <strong>2. Sketch &amp; Swap:</strong> Draw a fake inside any{' '}
                <strong>Fitting Room</strong>, then swap the{' '}
                <strong>Sneaker (1F)</strong>, <strong>Handbag (2F)</strong>,
                and <strong>Watch (2F)</strong>!
              </p>
              <p>
                <strong>3. Walk Like an NPC:</strong> Toggle{' '}
                <strong>Blend</strong> to stroll calmly with a shopping bag or
                mimic racks, cafe tables, and phones right beside shoppers!
              </p>
              <p>
                <strong>4. Escape:</strong> Cause chaos with{' '}
                <strong>Decoys</strong>, break out of Security if caught, and
                dash out the <strong>1F Exit Gate</strong> once all 3 are swapped!
              </p>
            </div>
            <button
              type="button"
              autoFocus
              onClick={() => {
                setIsHowToPlayOpen(false);
                gameAudio.playCrispClick();
              }}
              className="w-full min-h-[48px] rounded-xl border-[3px] border-[#1D2233] bg-[#18A999] hover:bg-[#0E6B62] text-white font-black text-base shadow-[0_4px_0_#1D2233]"
              style={{fontFamily: THEME.displayFont}}>
              Close
            </button>
          </div>
        </MenuOverlay>
      )}

      {/* FITTING ROOM FORGERY DRAWING MINIGAME */}
      {gameState.status === 'PLAYING' && activeForgeryItem && (
        <ForgeryModal
          itemId={activeForgeryItem}
          onComplete={handleForgeryComplete}
        />
      )}

      {/* SECURITY OFFICE JAILBREAK ESCAPE MINIGAME */}
      {gameState.status === 'PLAYING' && showJailbreak && (
        <JailbreakModal
          escapesLeft={Math.max(
            0,
            getConfig('maxJailbreaks') - escapesUsedRef.current,
          )}
          onResult={handleJailbreakResult}
        />
      )}

      {/* END-OF-RUN GALLERY OVERLAYS */}
      {gameState.status === 'GAME_OVER' && (
        <EndGalleryOverlay
          won={false}
          score={gameState.score}
          bestScore={bestScore}
          reason={endDetails.reason}
          ghostBonus={0}
          speedBonus={0}
          cloutBonus={0}
          forgeries={endDetails.forgeries}
          onPrimary={initGame}
          primaryLabel="TRY AGAIN"
        />
      )}

      {gameState.status === 'VICTORY' && (
        <EndGalleryOverlay
          won={true}
          score={gameState.score}
          bestScore={bestScore}
          reason={endDetails.reason}
          ghostBonus={endDetails.ghostBonus}
          speedBonus={endDetails.speedBonus}
          cloutBonus={endDetails.cloutBonus}
          forgeries={endDetails.forgeries}
          onPrimary={resetGame}
          primaryLabel="PLAY AGAIN"
        />
      )}
    </div>
  );
}
