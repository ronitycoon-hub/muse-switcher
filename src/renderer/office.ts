// Kantor 3D: a procedural low-poly office for the active team.
// Visual reference: Claw3D (https://github.com/iamlukethedev/Claw3D, MIT) —
// objects are built from primitives, no external models. Three.js is
// imported lazily by main.ts only when this page is opened.

import * as THREE from "three";
import { ICO } from "./icons";
import { renderMarkdown } from "../shared/markdown";

export type OfficeStatus = "idle" | "working" | "attention" | "offline";

export interface OfficeMember {
  id: string;
  accountId: string | null;
  name: string;
  role: string;
  color: string;
  status: OfficeStatus;
  isOrchestrator: boolean;
  activeTask: string;
}

export interface OfficeMessage {
  id: string;
  senderName: string;
  content: string;
  mine: boolean;
  color: string;
}

export interface OfficeLabels {
  title: string;
  freeLook: string;
  teamChat: string;
  send: string;
  messageTeam: string;
  messageAgent: string;
  sent: string;
  waitingReply: string;
  failed: string;
  noTeam: string;
  noMessages: string;
  activeTask: string;
  noActiveTask: string;
  statusIdle: string;
  statusWorking: string;
  statusAttention: string;
  statusOffline: string;
  close: string;
}

export interface OfficeData {
  teamName: string;
  members: OfficeMember[];
  messages: OfficeMessage[];
  meeting: boolean;
  labels: OfficeLabels;
}

export interface OfficeCallbacks {
  onSendTeam: (text: string) => Promise<void>;
  onSendPrivate: (accountId: string, text: string) => Promise<{ ok: boolean; error?: string }>;
  onReadPrivate: (accountId: string) => Promise<{ ok: boolean; text: string }>;
}

export interface OfficeHandle {
  update: (data: OfficeData) => void;
  setActive: (active: boolean) => void;
  dispose: () => void;
}

const STATUS_COLORS: Record<OfficeStatus, string> = {
  idle: "#22c55e",
  working: "#eab308",
  attention: "#ef4444",
  offline: "#9ca3af",
};

// Shared geometry/material caches keep draw setup cheap.
const unitBox = new THREE.BoxGeometry(1, 1, 1);
const unitCyl = new THREE.CylinderGeometry(0.5, 0.5, 1, 20);
const unitSphere = new THREE.SphereGeometry(0.5, 20, 14);
const materialCache = new Map<string, THREE.MeshStandardMaterial>();

function mat(color: string, rough = 0.85): THREE.MeshStandardMaterial {
  const key = `${color}|${rough}`;
  let m = materialCache.get(key);
  if (!m) {
    m = new THREE.MeshStandardMaterial({ color, roughness: rough, metalness: 0.04 });
    materialCache.set(key, m);
  }
  return m;
}

function box(
  parent: THREE.Object3D,
  w: number, h: number, d: number,
  color: string,
  x: number, y: number, z: number,
  ry = 0
): THREE.Mesh {
  const mesh = new THREE.Mesh(unitBox, mat(color));
  mesh.scale.set(w, h, d);
  mesh.position.set(x, y, z);
  mesh.rotation.y = ry;
  mesh.castShadow = true;
  mesh.receiveShadow = true;
  parent.add(mesh);
  return mesh;
}

function cyl(
  parent: THREE.Object3D,
  r: number, h: number,
  color: string,
  x: number, y: number, z: number
): THREE.Mesh {
  const mesh = new THREE.Mesh(unitCyl, mat(color));
  mesh.scale.set(r * 2, h, r * 2);
  mesh.position.set(x, y, z);
  mesh.castShadow = true;
  mesh.receiveShadow = true;
  parent.add(mesh);
  return mesh;
}

function ball(
  parent: THREE.Object3D,
  r: number,
  color: string,
  x: number, y: number, z: number
): THREE.Mesh {
  const mesh = new THREE.Mesh(unitSphere, mat(color, 0.6));
  mesh.scale.setScalar(r * 2);
  mesh.position.set(x, y, z);
  mesh.castShadow = true;
  parent.add(mesh);
  return mesh;
}

// ---------------------------------------------------------------- furniture

function chair(parent: THREE.Object3D, x: number, z: number, ry: number, color = "#3f4a5a"): void {
  const g = new THREE.Group();
  g.position.set(x, 0, z);
  g.rotation.y = ry;
  box(g, 0.62, 0.09, 0.58, color, 0, 0.52, 0);
  box(g, 0.62, 0.72, 0.09, color, 0, 0.95, 0.28);
  cyl(g, 0.05, 0.48, "#22262e", 0, 0.26, 0);
  for (let i = 0; i < 5; i++) {
    const a = (i / 5) * Math.PI * 2;
    ball(g, 0.055, "#22262e", Math.cos(a) * 0.3, 0.06, Math.sin(a) * 0.3);
  }
  parent.add(g);
}

function monitor(parent: THREE.Object3D, x: number, y: number, z: number, ry: number, screen = "#7dd3fc"): void {
  const g = new THREE.Group();
  g.position.set(x, y, z);
  g.rotation.y = ry;
  box(g, 0.95, 0.58, 0.05, "#1f2430", 0, 0.42, 0);
  const scr = box(g, 0.86, 0.49, 0.02, screen, 0, 0.42, 0.035);
  scr.material = new THREE.MeshStandardMaterial({ color: screen, emissive: screen, emissiveIntensity: 0.55, roughness: 0.4 });
  box(g, 0.5, 0.03, 0.03, "#e0f2fe", -0.14, 0.52, 0.05);
  box(g, 0.62, 0.03, 0.03, "#bae6fd", -0.08, 0.42, 0.05);
  box(g, 0.38, 0.03, 0.03, "#e0f2fe", -0.2, 0.32, 0.05);
  box(g, 0.09, 0.34, 0.09, "#2b303c", 0, 0.12, -0.05);
  box(g, 0.44, 0.04, 0.3, "#2b303c", 0, 0.02, 0);
  parent.add(g);
}

function keyboardMouse(parent: THREE.Object3D, x: number, y: number, z: number, ry: number): void {
  const g = new THREE.Group();
  g.position.set(x, y, z);
  g.rotation.y = ry;
  box(g, 0.78, 0.045, 0.28, "#e8e4da", 0, 0.03, 0);
  for (let r = 0; r < 3; r++)
    for (let c = 0; c < 9; c++)
      box(g, 0.062, 0.02, 0.062, "#c9c2b2", -0.32 + c * 0.08, 0.06, -0.08 + r * 0.08);
  const mouse = ball(g, 0.075, "#d8d2c4", 0.58, 0.045, 0.02);
  mouse.scale.y = 0.09;
  parent.add(g);
}

function deskSet(parent: THREE.Object3D, x: number, z: number, accent: string): void {
  box(parent, 1.9, 0.09, 0.95, "#c8a06a", x, 0.78, z);
  box(parent, 1.98, 0.05, 1.02, "#a97f4c", x, 0.72, z);
  for (const [dx, dz] of [[-0.85, -0.38], [0.85, -0.38], [-0.85, 0.38], [0.85, 0.38]] as const)
    box(parent, 0.08, 0.72, 0.08, "#6b543a", x + dx, 0.36, z + dz);
  box(parent, 0.5, 0.62, 0.8, "#8a6a44", x + 0.62, 0.4, z);
  box(parent, 0.4, 0.03, 0.03, "#5d4830", x + 0.62, 0.55, z + 0.42);
  monitor(parent, x - 0.12, 0.83, z - 0.24, 0);
  keyboardMouse(parent, x - 0.12, 0.83, z + 0.18, 0);
  box(parent, 0.34, 0.02, 0.46, "#ffffff", x + 0.62, 0.84, z + 0.12, 0.18);
  cyl(parent, 0.07, 0.14, accent, x - 0.78, 0.9, z + 0.22);
  chair(parent, x - 0.12, z + 0.95, 0);
}

function plant(parent: THREE.Object3D, x: number, z: number, s = 1): void {
  cyl(parent, 0.26 * s, 0.42 * s, "#b0563a", x, 0.21 * s, z);
  cyl(parent, 0.05 * s, 0.7 * s, "#5d7a43", x, 0.72 * s, z);
  for (let i = 0; i < 6; i++) {
    const a = (i / 6) * Math.PI * 2;
    const leaf = ball(parent, 0.3 * s, i % 2 ? "#3e7d44" : "#4c9455",
      x + Math.cos(a) * 0.28 * s, (1.25 + (i % 3) * 0.18) * s, z + Math.sin(a) * 0.28 * s);
    leaf.scale.y = 0.75 * s;
  }
  ball(parent, 0.36 * s, "#478a4e", x, 1.55 * s, z);
}

function bookshelf(parent: THREE.Object3D, x: number, z: number, ry: number): void {
  const g = new THREE.Group();
  g.position.set(x, 0, z);
  g.rotation.y = ry;
  box(g, 1.5, 2.1, 0.34, "#7a5c3e", 0, 1.05, 0);
  const colors = ["#b5443c", "#38618c", "#3e7d44", "#d9a441", "#6d4c8c", "#2e7f86"];
  for (let shelf = 0; shelf < 4; shelf++) {
    box(g, 1.36, 0.05, 0.3, "#93714d", 0, 0.32 + shelf * 0.48, 0.04);
    let bx = -0.6;
    for (let i = 0; i < 7; i++) {
      const bw = 0.09 + ((i * 37 + shelf * 13) % 5) * 0.018;
      box(g, bw, 0.34, 0.2, colors[(i + shelf * 2) % colors.length], bx, 0.52 + shelf * 0.48, 0.06);
      bx += bw + 0.035;
    }
  }
  parent.add(g);
}

function painting(parent: THREE.Object3D, x: number, y: number, z: number, ry: number, c1: string, c2: string): void {
  const g = new THREE.Group();
  g.position.set(x, y, z);
  g.rotation.y = ry;
  box(g, 1.25, 0.9, 0.06, "#4a3826", 0, 0, 0);
  box(g, 1.1, 0.75, 0.03, c1, 0, 0, 0.035);
  ball(g, 0.17, c2, -0.28, 0.14, 0.06);
  box(g, 0.95, 0.2, 0.02, c2, 0, -0.24, 0.055);
  parent.add(g);
}

function floorLamp(parent: THREE.Object3D, x: number, z: number): void {
  cyl(parent, 0.2, 0.05, "#3a3f4a", x, 0.03, z);
  cyl(parent, 0.035, 1.55, "#3a3f4a", x, 0.82, z);
  const shade = cyl(parent, 0.3, 0.42, "#f3d9a4", x, 1.72, z);
  shade.material = new THREE.MeshStandardMaterial({
    color: "#f3d9a4", emissive: "#ffca7a", emissiveIntensity: 0.7, roughness: 0.9,
  });
}

function trashBin(parent: THREE.Object3D, x: number, z: number): void {
  cyl(parent, 0.2, 0.46, "#8b939e", x, 0.23, z);
  cyl(parent, 0.215, 0.05, "#6d757f", x, 0.47, z);
  ball(parent, 0.09, "#ffffff", x + 0.3, 0.09, z + 0.18);
}

// ------------------------------------------------------------------- rooms

const W = 17; // half width  (x: -17..17)
const D = 11; // half depth  (z: -11..11)
const WALL_H = 2.7;

function wallRun(
  parent: THREE.Object3D,
  x1: number, z1: number, x2: number, z2: number,
  color = "#e7dfd2", h = WALL_H
): void {
  const len = Math.hypot(x2 - x1, z2 - z1);
  const ry = Math.atan2(x2 - x1, z2 - z1) + Math.PI / 2;
  const cx = (x1 + x2) / 2;
  const cz = (z1 + z2) / 2;
  box(parent, len, h, 0.22, color, cx, h / 2, cz, ry);
  box(parent, len, 0.16, 0.3, "#b8a888", cx, h + 0.05, cz, ry); // trim
  box(parent, len, 0.22, 0.28, "#cbbc9e", cx, 0.11, cz, ry); // skirting
  // panel grooves
  const panels = Math.max(1, Math.floor(len / 2.4));
  for (let i = 1; i < panels; i++) {
    const t = i / panels;
    box(parent, 0.07, h - 0.5, 0.26, "#d8cdb6", x1 + (x2 - x1) * t, h / 2, z1 + (z2 - z1) * t, ry);
  }
}

function windowWall(parent: THREE.Object3D, x1: number, z: number, x2: number): void {
  // Back wall with window band: sill, glass, mullions, header.
  const len = Math.abs(x2 - x1);
  const cx = (x1 + x2) / 2;
  box(parent, len, 0.85, 0.22, "#e7dfd2", cx, 0.42, z);
  box(parent, len, 0.55, 0.22, "#e7dfd2", cx, WALL_H - 0.27, z);
  const glass = box(parent, len, 1.3, 0.06, "#bfe3f2", cx, 1.5, z);
  glass.material = new THREE.MeshStandardMaterial({
    color: "#bfe3f2", transparent: true, opacity: 0.45, roughness: 0.15, metalness: 0.1,
  });
  const mullions = Math.floor(len / 2.2);
  for (let i = 0; i <= mullions; i++)
    box(parent, 0.12, 1.36, 0.16, "#8a7a5c", x1 + (len / Math.max(1, mullions)) * i, 1.5, z);
  box(parent, len, 0.14, 0.3, "#b8a888", cx, WALL_H + 0.05, z);
}

function glassWall(parent: THREE.Object3D, x1: number, z1: number, x2: number, z2: number): void {
  const len = Math.hypot(x2 - x1, z2 - z1);
  const ry = Math.atan2(x2 - x1, z2 - z1) + Math.PI / 2;
  const cx = (x1 + x2) / 2;
  const cz = (z1 + z2) / 2;
  const glass = box(parent, len, WALL_H - 0.3, 0.05, "#9fd4e8", cx, WALL_H / 2, cz, ry);
  glass.material = new THREE.MeshStandardMaterial({
    color: "#9fd4e8", transparent: true, opacity: 0.32, roughness: 0.1, metalness: 0.15,
  });
  box(parent, len, 0.18, 0.14, "#2c3542", cx, WALL_H - 0.05, cz, ry);
  box(parent, len, 0.18, 0.14, "#2c3542", cx, 0.12, cz, ry);
  const posts = Math.max(2, Math.round(len / 1.8));
  for (let i = 0; i <= posts; i++) {
    const t = i / posts;
    box(parent, 0.11, WALL_H, 0.13, "#2c3542", x1 + (x2 - x1) * t, WALL_H / 2, z1 + (z2 - z1) * t, ry);
  }
  // frosted stripe
  const stripe = box(parent, len, 0.34, 0.06, "#d9eef7", cx, 1.35, cz, ry);
  stripe.material = new THREE.MeshStandardMaterial({
    color: "#d9eef7", transparent: true, opacity: 0.75, roughness: 0.6,
  });
}

function rug(parent: THREE.Object3D, w: number, d: number, color: string, x: number, z: number): void {
  const r = box(parent, w, 0.035, d, color, x, 0.02, z);
  r.castShadow = false;
  const inner = box(parent, w - 0.5, 0.04, d - 0.5, color, x, 0.025, z);
  inner.material = mat(color, 1);
  inner.castShadow = false;
}

function serverRack(parent: THREE.Object3D, x: number, z: number, ry: number, seed: number): THREE.Mesh[] {
  const g = new THREE.Group();
  g.position.set(x, 0, z);
  g.rotation.y = ry;
  box(g, 1.5, 2.5, 0.9, "#232a36", 0, 1.25, 0);
  box(g, 1.56, 0.1, 0.96, "#161c26", 0, 2.55, 0);
  const lights: THREE.Mesh[] = [];
  for (let row = 0; row < 7; row++) {
    box(g, 1.3, 0.26, 0.04, "#2e3747", 0, 0.32 + row * 0.32, 0.47);
    box(g, 0.7, 0.05, 0.02, "#141a24", -0.22, 0.32 + row * 0.32, 0.5);
    for (let i = 0; i < 4; i++) {
      const c = ["#34d399", "#38bdf8", "#fbbf24", "#34d399"][(i + row + seed) % 4];
      const led = ball(g, 0.028, c, 0.34 + i * 0.1, 0.32 + row * 0.32, 0.5);
      led.material = new THREE.MeshStandardMaterial({ color: c, emissive: c, emissiveIntensity: 1.6 });
      lights.push(led);
    }
  }
  parent.add(g);
  return lights;
}

function sofa(parent: THREE.Object3D, x: number, z: number, ry: number, color = "#5b7fa6"): void {
  const g = new THREE.Group();
  g.position.set(x, 0, z);
  g.rotation.y = ry;
  box(g, 2.5, 0.5, 1.05, color, 0, 0.38, 0);
  box(g, 2.5, 0.85, 0.28, color, 0, 0.85, -0.42);
  box(g, 0.32, 0.42, 1.05, color, -1.28, 0.72, 0);
  box(g, 0.32, 0.42, 1.05, color, 1.28, 0.72, 0);
  box(g, 1.08, 0.18, 0.9, "#6d90b8", -0.58, 0.68, 0.04);
  box(g, 1.08, 0.18, 0.9, "#6d90b8", 0.58, 0.68, 0.04);
  box(g, 0.5, 0.5, 0.16, "#e8b04b", -0.85, 0.92, -0.28, 0.2);
  box(g, 0.5, 0.5, 0.16, "#c65b4e", 0.85, 0.92, -0.28, -0.15);
  for (const [dx, dz] of [[-1.15, -0.42], [1.15, -0.42], [-1.15, 0.42], [1.15, 0.42]] as const)
    cyl(g, 0.05, 0.16, "#3a3f4a", dx, 0.08, dz);
  parent.add(g);
}

function pingPongTable(parent: THREE.Object3D, x: number, z: number): void {
  const g = new THREE.Group();
  g.position.set(x, 0, z);
  box(g, 3.1, 0.09, 1.7, "#1d5c46", 0, 0.82, 0);
  box(g, 3.2, 0.05, 1.8, "#e8e4da", 0, 0.78, 0);
  box(g, 0.05, 0.02, 1.7, "#ffffff", 0, 0.875, 0);
  box(g, 3.1, 0.02, 0.05, "#ffffff", 0, 0.875, 0);
  // net
  const net = box(g, 0.03, 0.24, 1.86, "#dfe6ee", 0, 0.99, 0);
  net.material = new THREE.MeshStandardMaterial({
    color: "#dfe6ee", transparent: true, opacity: 0.55, roughness: 0.9,
  });
  box(g, 0.05, 0.05, 1.9, "#ffffff", 0, 1.12, 0);
  cyl(g, 0.035, 0.34, "#2c3542", 0, 0.97, -0.95);
  cyl(g, 0.035, 0.34, "#2c3542", 0, 0.97, 0.95);
  for (const [dx, dz] of [[-1.35, -0.7], [1.35, -0.7], [-1.35, 0.7], [1.35, 0.7]] as const)
    box(g, 0.09, 0.78, 0.09, "#3a3f4a", dx, 0.39, dz);
  // spare paddles on the table
  for (const [px, pz, c] of [[-1.15, 0.45, "#b5443c"], [1.2, -0.5, "#22262e"]] as const) {
    const p = cyl(g, 0.17, 0.03, c, px, 0.89, pz);
    p.scale.z = 0.4;
    box(g, 0.07, 0.03, 0.22, "#c8a06a", px, 0.89, pz + 0.26);
  }
  parent.add(g);
}

interface FoosballParts {
  rods: THREE.Group[];
  ballMesh: THREE.Mesh;
}

function foosballTable(parent: THREE.Object3D, x: number, z: number): FoosballParts {
  const g = new THREE.Group();
  g.position.set(x, 0, z);
  // cabinet + legs
  box(g, 2.7, 0.42, 1.55, "#6e4a2f", 0, 0.78, 0);
  box(g, 2.82, 0.09, 1.67, "#54371f", 0, 1.02, 0);
  for (const [dx, dz] of [[-1.18, -0.62], [1.18, -0.62], [-1.18, 0.62], [1.18, 0.62]] as const)
    box(g, 0.14, 0.6, 0.14, "#4a3018", dx, 0.3, dz);
  // pitch: mowing stripes, full line markings, goals with nets
  for (let i = 0; i < 8; i++)
    box(g, 0.305, 0.04, 1.3, i % 2 ? "#2e8b57" : "#359763", -1.07 + i * 0.305, 1.0, 0);
  const line = (w: number, d: number, lx: number, lz: number) =>
    box(g, w, 0.016, d, "#ffffff", lx, 1.032, lz);
  line(2.44, 0.04, 0, -0.63);
  line(2.44, 0.04, 0, 0.63);
  line(0.04, 1.3, -1.2, 0);
  line(0.04, 1.3, 1.2, 0);
  line(0.045, 1.3, 0, 0); // halfway
  const circle = new THREE.Mesh(new THREE.RingGeometry(0.24, 0.29, 28), mat("#ffffff"));
  circle.rotation.x = -Math.PI / 2;
  circle.position.set(0, 1.032, 0);
  g.add(circle);
  cyl(g, 0.035, 0.016, "#ffffff", 0, 1.032, 0); // center spot
  for (const sx of [-1, 1]) {
    // penalty box + goalkeeper box + penalty spot
    line(0.04, 0.86, sx * 0.78, 0);
    line(0.44, 0.04, sx * 0.99, -0.43);
    line(0.44, 0.04, sx * 0.99, 0.43);
    line(0.04, 0.5, sx * 1.02, 0);
    line(0.2, 0.04, sx * 1.11, -0.25);
    line(0.2, 0.04, sx * 1.11, 0.25);
    cyl(g, 0.03, 0.016, "#ffffff", sx * 0.9, 1.032, 0);
    // goal mouth with net behind it
    box(g, 0.05, 0.26, 0.06, "#e8edf2", sx * 1.22, 1.13, -0.26);
    box(g, 0.05, 0.26, 0.06, "#e8edf2", sx * 1.22, 1.13, 0.26);
    box(g, 0.05, 0.06, 0.58, "#e8edf2", sx * 1.22, 1.27, 0);
    const net = box(g, 0.2, 0.24, 0.52, "#dfe6ee", sx * 1.33, 1.12, 0);
    net.material = new THREE.MeshStandardMaterial({
      color: "#dfe6ee", transparent: true, opacity: 0.45, roughness: 0.9,
    });
  }
  // corner arcs
  for (const [cx, cz] of [[-1.2, -0.63], [1.2, -0.63], [-1.2, 0.63], [1.2, 0.63]] as const) {
    const arc = new THREE.Mesh(new THREE.RingGeometry(0.09, 0.125, 12), mat("#ffffff"));
    arc.rotation.x = -Math.PI / 2;
    arc.position.set(cx, 1.032, cz);
    g.add(arc);
  }
  // score abacus on both long rails
  for (const sz of [-1, 1]) {
    const rail = cyl(g, 0.018, 0.9, "#c7ccd4", 0, 1.1, sz * 0.8);
    rail.rotation.z = Math.PI / 2;
    for (let i = 0; i < 6; i++)
      ball(g, 0.045, i < 3 ? "#c0392b" : "#2456a6", -0.36 + i * 0.13, 1.1, sz * 0.8);
  }
  // rods with mini players, alternating team colors
  const rods: THREE.Group[] = [];
  const rodXs = [-1.02, -0.68, -0.34, 0, 0.34, 0.68, 1.02];
  const counts = [1, 2, 3, 5, 3, 2, 1];
  rodXs.forEach((rx, i) => {
    const rod = new THREE.Group();
    rod.position.set(rx, 1.22, 0);
    const bar = cyl(rod, 0.022, 2.15, "#c7ccd4", 0, 0, 0);
    bar.rotation.x = Math.PI / 2;
    const teamColor = i % 2 === 0 ? "#c0392b" : "#2456a6";
    const n = counts[i];
    for (let p = 0; p < n; p++) {
      const pz = n === 1 ? 0 : -0.48 + (p / (n - 1)) * 0.96;
      // mini player: head, torso in team color, shorts, one kicking leg
      ball(rod, 0.05, "#f2c9a0", 0, 0.03, pz);
      box(rod, 0.1, 0.16, 0.13, teamColor, 0, -0.1, pz);
      box(rod, 0.1, 0.07, 0.13, "#f4f7fa", 0, -0.21, pz);
      box(rod, 0.09, 0.13, 0.07, "#f2c9a0", 0, -0.3, pz - 0.03);
      box(rod, 0.11, 0.045, 0.09, "#22262e", 0, -0.375, pz - 0.03);
    }
    // handle on the side the team plays from
    const side = i % 2 === 0 ? 1 : -1;
    const handle = cyl(rod, 0.045, 0.3, "#22262e", 0, 0, side * 1.12);
    handle.rotation.x = Math.PI / 2;
    g.add(rod);
    rods.push(rod);
  });
  const ballMesh = ball(g, 0.055, "#ffffff", 0, 1.08, 0);
  parent.add(g);
  return { rods, ballMesh };
}

// ------------------------------------------------------------------ agents

type Pose = "stand" | "walk" | "sit" | "play";

interface AgentFigure {
  member: OfficeMember;
  group: THREE.Group;
  body: THREE.Group;
  armL: THREE.Group;
  armR: THREE.Group;
  paddle: THREE.Group;
  legL: THREE.Group;
  legR: THREE.Group;
  card: THREE.Sprite;
  cardKey: string;
  pos: THREE.Vector3;
  target: THREE.Vector3;
  path: THREE.Vector3[];
  facing: number;
  pose: Pose;
  phase: number;
  idleSlot: number;
  idleUntil: number;
  seatYaw: number;
}

function mixWithWhite(hex: string, amount: number): string {
  const m = /^#?([0-9a-f]{6})$/i.exec(hex.trim());
  if (!m) return "#ffffff";
  const n = parseInt(m[1], 16);
  const ch = (v: number) => Math.round(v + (255 - v) * amount);
  return `rgb(${ch((n >> 16) & 255)},${ch((n >> 8) & 255)},${ch(n & 255)})`;
}

function cardTexture(member: OfficeMember): { tex: THREE.CanvasTexture; aspect: number } {
  const measure = document.createElement("canvas").getContext("2d")!;
  measure.font = "700 34px system-ui, sans-serif";
  const nameW = measure.measureText(member.name).width;
  measure.font = "500 26px system-ui, sans-serif";
  const role = member.role || "—";
  const roleW = measure.measureText(role).width;
  const width = Math.ceil(Math.max(nameW, roleW) + 104);
  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = 112;
  const ctx = canvas.getContext("2d")!;
  // soft tint of the member's own color, darker accent bar on the left
  ctx.fillStyle = mixWithWhite(member.color, 0.86);
  ctx.strokeStyle = member.color;
  ctx.lineWidth = 3;
  ctx.beginPath();
  ctx.roundRect(3, 3, width - 6, 106, 22);
  ctx.fill();
  ctx.stroke();
  ctx.fillStyle = member.color;
  ctx.beginPath();
  ctx.roundRect(3, 3, 16, 106, 8);
  ctx.fill();
  ctx.fillStyle = STATUS_COLORS[member.status];
  ctx.beginPath();
  ctx.arc(48, 40, 13, 0, Math.PI * 2);
  ctx.fill();
  ctx.fillStyle = "#1c2129";
  ctx.font = "700 34px system-ui, sans-serif";
  ctx.textBaseline = "middle";
  ctx.fillText(member.name, 74, 40);
  ctx.fillStyle = "#4b5563";
  ctx.font = "500 26px system-ui, sans-serif";
  ctx.fillText(role, 74, 80);
  const tex = new THREE.CanvasTexture(canvas);
  tex.anisotropy = 4;
  return { tex, aspect: width / 112 };
}

function buildAgent(member: OfficeMember): AgentFigure {
  const group = new THREE.Group();
  const body = new THREE.Group();
  group.add(body);
  const skin = "#f2c9a0";
  const pants = "#39414f";
  // torso in the member's bubble color, plain head like Claw3D
  const torso = box(body, 0.56, 0.72, 0.36, member.color, 0, 1.02, 0);
  torso.geometry = unitBox;
  box(body, 0.58, 0.14, 0.38, member.color, 0, 1.42, 0);
  const head = ball(body, 0.3, skin, 0, 1.78, 0);
  head.scale.y = 0.66;
  const hair = ball(body, 0.325, "#3a2e26", 0, 1.93, -0.05);
  hair.scale.y = 0.52;
  ball(body, 0.04, "#22262e", -0.11, 1.8, 0.27);
  ball(body, 0.04, "#22262e", 0.11, 1.8, 0.27);
  const mkLimb = (x: number, y: number, color: string, len: number, thick: number) => {
    const pivot = new THREE.Group();
    pivot.position.set(x, y, 0);
    box(pivot, thick, len, thick, color, 0, -len / 2, 0);
    body.add(pivot);
    return pivot;
  };
  const armL = mkLimb(-0.37, 1.32, member.color, 0.58, 0.16);
  const armR = mkLimb(0.37, 1.32, member.color, 0.58, 0.16);
  ball(armL, 0.09, skin, 0, -0.62, 0);
  ball(armR, 0.09, skin, 0, -0.62, 0);
  // ping pong paddle held in the right hand, shown only while playing
  const paddle = new THREE.Group();
  paddle.position.set(0, -0.66, 0.04);
  const blade = cyl(paddle, 0.17, 0.03, "#b5443c", 0, -0.16, 0.02);
  blade.rotation.x = Math.PI / 2;
  box(paddle, 0.07, 0.2, 0.04, "#c8a06a", 0, 0.02, 0);
  paddle.visible = false;
  armR.add(paddle);
  const legL = mkLimb(-0.16, 0.68, pants, 0.62, 0.2);
  const legR = mkLimb(0.16, 0.68, pants, 0.62, 0.2);
  box(legL, 0.2, 0.1, 0.34, "#22262e", 0, -0.66, 0.06);
  box(legR, 0.2, 0.1, 0.34, "#22262e", 0, -0.66, 0.06);
  // invisible hit proxy for raycast clicks
  const hit = new THREE.Mesh(
    new THREE.CylinderGeometry(0.55, 0.55, 2.3, 8),
    new THREE.MeshBasicMaterial({ visible: false })
  );
  hit.position.y = 1.15;
  hit.userData.memberId = member.id;
  group.add(hit);

  const { tex, aspect } = cardTexture(member);
  const card = new THREE.Sprite(
    new THREE.SpriteMaterial({ map: tex, transparent: true, depthTest: false })
  );
  card.scale.set(0.66 * aspect, 0.66, 1);
  card.position.y = 2.55;
  card.renderOrder = 10;
  group.add(card);

  return {
    member,
    group,
    body,
    armL,
    armR,
    paddle,
    legL,
    legR,
    card,
    cardKey: `${member.name}|${member.role}|${member.status}|${member.color}`,
    pos: new THREE.Vector3(),
    target: new THREE.Vector3(),
    path: [],
    facing: 0,
    pose: "stand",
    phase: Math.random() * Math.PI * 2,
    idleSlot: 0,
    idleUntil: 0,
    seatYaw: 0,
  };
}

function refreshCard(agent: AgentFigure): void {
  const key = `${agent.member.name}|${agent.member.role}|${agent.member.status}|${agent.member.color}`;
  if (key === agent.cardKey) return;
  agent.cardKey = key;
  const material = agent.card.material as THREE.SpriteMaterial;
  material.map?.dispose();
  const { tex, aspect } = cardTexture(agent.member);
  material.map = tex;
  agent.card.scale.set(0.66 * aspect, 0.66, 1);
  material.needsUpdate = true;
}

// ------------------------------------------------------------------- scene

const LEADER_SEAT = new THREE.Vector3(-14.6, 0, -7.1);
const MEETING_CENTER = new THREE.Vector3(-13.5, 0, 7.2);
const PINGPONG = new THREE.Vector3(11.6, 0, 5.0);
const FOOSBALL = new THREE.Vector3(14.6, 0, 9.2);
const SOFA_SEATS = [new THREE.Vector3(8.6, 0, 9.6), new THREE.Vector3(9.9, 0, 9.6)];
const WANDER_POINTS = [
  new THREE.Vector3(13.5, 0, -6.2), // server console
  new THREE.Vector3(8.2, 0, 7.6), // lounge
  new THREE.Vector3(-1, 0, 8.6), // work aisle south
  new THREE.Vector3(5.8, 0, -1), // work aisle east
  new THREE.Vector3(-13.5, 0, 4.9), // meeting door
  new THREE.Vector3(12.6, 0, 7.4), // between games
  new THREE.Vector3(-8.6, 0, -2), // work aisle west
];

function deskPositions(count: number): THREE.Vector3[] {
  const out: THREE.Vector3[] = [];
  const cols = count <= 4 ? Math.max(1, count) : count <= 9 ? 3 : 4;
  for (let i = 0; i < count; i++) {
    const col = i % cols;
    const row = Math.floor(i / cols);
    out.push(new THREE.Vector3(-7.6 + col * 3.7, 0, -7.2 + row * 3.9));
  }
  return out;
}

function buildStaticScene(scene: THREE.Scene): { leds: THREE.Mesh[]; foosball: FoosballParts; pongBall: THREE.Mesh } {
  const root = new THREE.Group();
  scene.add(root);
  // floor: warm wood planks + room tint zones
  const floor = box(root, W * 2 + 1.2, 0.18, D * 2 + 1.2, "#c9a877", 0, -0.09, 0);
  floor.castShadow = false;
  for (let x = -W; x <= W; x += 2.15) {
    const seam = box(root, 0.045, 0.012, D * 2, "#b89468", x, 0.006, 0);
    seam.castShadow = false;
  }
  rug(root, 12.5, 9.5, "#93a5ba", -2.2, -2.6);
  rug(root, 5.6, 5.6, "#8c6d8f", MEETING_CENTER.x, MEETING_CENTER.z);
  rug(root, 9.6, 7.4, "#6f9a7d", 11.8, 6.8);
  rug(root, 5.8, 5.8, "#5d6b82", -13.7, -7.7);
  const serverFloor = box(root, 6.8, 0.03, 6.3, "#2b3342", 13.5, 0.015, -7.7);
  serverFloor.castShadow = false;

  // perimeter: window back wall, side walls, low front wall for the camera
  windowWall(root, -W, -D, W);
  wallRun(root, -W, -D, -W, D);
  wallRun(root, W, -D, W, D);
  wallRun(root, -W, D, W, D, "#e7dfd2", 0.95);

  // leader room partitions (door gaps on east + south)
  wallRun(root, -10.5, -D, -10.5, -6.2);
  wallRun(root, -W, -4.5, -12.2, -4.5);
  // meeting room partitions
  wallRun(root, -10, 5.6, -10, D);
  wallRun(root, -W, 3.5, -12.4, 3.5);
  // lounge half partitions
  wallRun(root, 6.5, 6.2, 6.5, D, "#e7dfd2", 1.5);
  wallRun(root, 11.5, 2.5, W, 2.5, "#e7dfd2", 1.5);
  // server room: glass on west + south, door gap at south-west
  glassWall(root, 10, -D, 10, -4.5);
  glassWall(root, 12.1, -4.5, W, -4.5);
  // restricted sign mounted flat on the south glass, between two posts
  box(root, 1.15, 0.5, 0.06, "#b5443c", 12.92, 1.9, -4.44);
  box(root, 0.85, 0.09, 0.03, "#ffffff", 12.92, 1.98, -4.4);
  box(root, 0.6, 0.09, 0.03, "#ffffff", 12.92, 1.8, -4.4);

  // leader room: L desk, chair, shelf, lamp, painting
  box(root, 3.1, 0.09, 1.0, "#8a6a44", -14.6, 0.8, -8.6);
  box(root, 1.0, 0.09, 2.6, "#8a6a44", -16.1, 0.8, -7.4);
  box(root, 0.1, 0.76, 0.9, "#6b543a", -13.2, 0.4, -8.6);
  box(root, 0.9, 0.76, 0.1, "#6b543a", -16.1, 0.4, -6.3);
  monitor(root, -14.9, 0.85, -8.85, 0, "#a5b4fc");
  monitor(root, -16.15, 0.85, -7.6, Math.PI / 2, "#a5b4fc");
  keyboardMouse(root, -14.7, 0.85, -8.25, 0);
  chair(root, LEADER_SEAT.x, LEADER_SEAT.z, 0, "#4c3a5e");
  bookshelf(root, -11.3, -10.55, 0);
  floorLamp(root, -16.3, -5.3);
  painting(root, -14.6, 1.85, -10.82, 0, "#33415e", "#e8b04b");
  plant(root, -11.2, -5.4, 0.9);
  trashBin(root, -12.9, -6.9);

  // server room: two racks + console in the middle
  const leds = [
    ...serverRack(root, 11.7, -9.9, 0, 0),
    ...serverRack(root, 15.3, -9.9, 0, 2),
  ];
  box(root, 2.0, 0.09, 0.9, "#39414f", 13.5, 0.8, -7.6);
  box(root, 0.09, 0.76, 0.8, "#232a36", 12.6, 0.4, -7.6);
  box(root, 0.09, 0.76, 0.8, "#232a36", 14.4, 0.4, -7.6);
  monitor(root, 13.15, 0.85, -7.85, 0, "#34d399");
  monitor(root, 13.95, 0.85, -7.85, 0, "#38bdf8");
  keyboardMouse(root, 13.5, 0.85, -7.35, 0);
  chair(root, 13.5, -6.55, 0, "#232a36");
  box(root, 1.4, 0.06, 0.5, "#161c26", 13.5, 2.95, -9.9);
  for (let i = 0; i < 5; i++) ball(root, 0.035, "#38bdf8", 13.05 + i * 0.22, 2.9, -9.62);

  // meeting room: round table, chairs, papers, whiteboard
  cyl(root, 1.55, 0.1, "#a97f4c", MEETING_CENTER.x, 0.8, MEETING_CENTER.z);
  cyl(root, 1.62, 0.05, "#8a6a44", MEETING_CENTER.x, 0.74, MEETING_CENTER.z);
  cyl(root, 0.16, 0.72, "#6b543a", MEETING_CENTER.x, 0.37, MEETING_CENTER.z);
  cyl(root, 0.62, 0.07, "#6b543a", MEETING_CENTER.x, 0.04, MEETING_CENTER.z);
  for (let i = 0; i < 8; i++) {
    const a = (i / 8) * Math.PI * 2 + 0.39;
    const px = MEETING_CENTER.x + Math.cos(a) * 1.02;
    const pz = MEETING_CENTER.z + Math.sin(a) * 1.02;
    box(root, 0.42, 0.015, 0.56, "#ffffff", px, 0.865, pz, -a + Math.PI / 2);
    box(root, 0.3, 0.012, 0.04, "#9db2cc", px, 0.878, pz, -a + Math.PI / 2);
    cyl(root, 0.06, 0.13, ["#b5443c", "#38618c", "#3e7d44", "#d9a441"][i % 4],
      MEETING_CENTER.x + Math.cos(a + 0.3) * 1.28, 0.92, MEETING_CENTER.z + Math.sin(a + 0.3) * 1.28);
    chair(root, MEETING_CENTER.x + Math.cos(a) * 2.25, MEETING_CENTER.z + Math.sin(a) * 2.25, Math.PI / 2 - a, "#5e4a6b");
  }
  box(root, 2.6, 1.5, 0.07, "#f4f7fa", -16.8, 1.65, 7.2, Math.PI / 2);
  box(root, 2.7, 0.08, 0.1, "#8b939e", -16.8, 2.44, 7.2, Math.PI / 2);
  for (let i = 0; i < 4; i++)
    box(root, 0.03, 0.05, 1.5 - i * 0.28, ["#38618c", "#b5443c", "#3e7d44", "#38618c"][i], -16.74, 2.0 - i * 0.28, 6.9, 0);
  plant(root, -16.2, 10.2, 1.1);
  floorLamp(root, -11.0, 10.2);
  trashBin(root, -10.7, 4.3);

  // lounge: sofa, coffee table, ping pong, foosball, fridge, dispenser
  sofa(root, 9.25, 9.9, Math.PI);
  box(root, 1.5, 0.07, 0.75, "#8a6a44", 9.25, 0.42, 8.35);
  box(root, 0.08, 0.4, 0.65, "#6b543a", 8.6, 0.2, 8.35);
  box(root, 0.08, 0.4, 0.65, "#6b543a", 9.9, 0.2, 8.35);
  box(root, 0.5, 0.06, 0.36, "#b5443c", 9.0, 0.49, 8.3, 0.3);
  cyl(root, 0.07, 0.14, "#38618c", 9.65, 0.53, 8.45);
  pingPongTable(root, PINGPONG.x, PINGPONG.z);
  const foosball = foosballTable(root, FOOSBALL.x, FOOSBALL.z);
  const pongBall = ball(root, 0.07, "#ffffff", PINGPONG.x, 1.05, PINGPONG.z);
  // fridge + water dispenser along the lounge north partition
  box(root, 0.95, 1.95, 0.8, "#d7dde5", 15.9, 0.98, 3.6);
  box(root, 0.8, 0.04, 0.03, "#aab4c0", 15.9, 1.32, 4.02);
  box(root, 0.05, 0.5, 0.05, "#8b939e", 15.55, 1.05, 4.03);
  box(root, 0.3, 0.4, 0.02, "#f6c453", 16.05, 1.62, 4.01);
  box(root, 0.42, 1.05, 0.42, "#e8edf2", 14.55, 0.53, 3.55);
  const bottle = cyl(root, 0.17, 0.5, "#7cc4e8", 14.55, 1.32, 3.55);
  bottle.material = new THREE.MeshStandardMaterial({
    color: "#7cc4e8", transparent: true, opacity: 0.75, roughness: 0.25,
  });
  box(root, 0.24, 0.3, 0.05, "#39414f", 14.55, 0.72, 3.78);
  plant(root, 7.3, 3.6, 1.15);
  plant(root, 16.2, 10.2, 1.0);
  floorLamp(root, 7.4, 10.3);
  painting(root, 12.5, 1.9, 2.32, 0, "#2e5e4e", "#f2e3c6");
  trashBin(root, 13.1, 3.4);
  bookshelf(root, 7.15, 5.2, Math.PI / 2);

  // work-area decor
  plant(root, -9.6, -10.1, 1.2);
  plant(root, 5.9, -10.1, 1.1);
  plant(root, -9.6, 9.9, 1.0);
  painting(root, -3.5, 1.9, -10.82, 0, "#7a4a63", "#f2d5e0");
  painting(root, 1.5, 1.9, -10.82, 0, "#33526b", "#bfe3f2");
  box(root, 0.07, 1.5, 2.8, "#f4f7fa", -16.82, 1.65, -1.5);
  for (let i = 0; i < 3; i++)
    box(root, 0.03, 0.05, 1.7 - i * 0.35, ["#38618c", "#3e7d44", "#b5443c"][i], -16.76, 2.0 - i * 0.3, -1.9);
  trashBin(root, 5.7, 8.8);
  floorLamp(root, 5.8, -9.9);

  return { leds, foosball, pongBall };
}

// ------------------------------------------------------------------- mount

function escHtml(s: string): string {
  return s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");
}

export function mountOffice(
  container: HTMLElement,
  initial: OfficeData,
  callbacks: OfficeCallbacks
): OfficeHandle {
  container.innerHTML = `
    <div class="office-canvas"></div>
    <div class="office-toolbar">
      <span class="office-title"></span>
      <button type="button" class="office-chip" data-office-freelook></button>
      <button type="button" class="office-chip" data-office-teamchat></button>
    </div>
    <div class="office-empty" hidden></div>
    <aside class="office-panel office-agent-panel" hidden>
      <button type="button" class="office-panel-close" data-office-close-agent aria-label="Close">×</button>
      <div class="office-agent-head"><span class="office-dot"></span><div>
        <strong data-office-agent-name></strong><small data-office-agent-role></small>
      </div></div>
      <div class="office-agent-meta" data-office-agent-status></div>
      <div class="office-agent-meta" data-office-agent-task></div>
      <div class="office-chat-list office-private-list" data-office-private-list></div>
      <div class="office-send-row">
        <input type="text" data-office-private-input />
        <button type="button" data-office-private-send></button>
      </div>
      <div class="office-send-note" data-office-private-note></div>
    </aside>
    <aside class="office-panel office-chat-panel" hidden>
      <button type="button" class="office-panel-close" data-office-close-chat aria-label="Close">×</button>
      <strong data-office-chat-title></strong>
      <div class="office-chat-list" data-office-chat-list></div>
      <div class="office-send-row">
        <input type="text" data-office-team-input />
        <button type="button" data-office-team-send></button>
      </div>
    </aside>`;
  const canvasHost = container.querySelector<HTMLElement>(".office-canvas")!;
  const titleEl = container.querySelector<HTMLElement>(".office-title")!;
  const emptyEl = container.querySelector<HTMLElement>(".office-empty")!;
  const freeLookBtn = container.querySelector<HTMLButtonElement>("[data-office-freelook]")!;
  const teamChatBtn = container.querySelector<HTMLButtonElement>("[data-office-teamchat]")!;
  const agentPanel = container.querySelector<HTMLElement>(".office-agent-panel")!;
  const chatPanel = container.querySelector<HTMLElement>(".office-chat-panel")!;
  const chatList = container.querySelector<HTMLElement>("[data-office-chat-list]")!;
  const teamInput = container.querySelector<HTMLInputElement>("[data-office-team-input]")!;
  const privateInput = container.querySelector<HTMLInputElement>("[data-office-private-input]")!;
  const privateNote = container.querySelector<HTMLElement>("[data-office-private-note]")!;
  const privateList = container.querySelector<HTMLElement>("[data-office-private-list]")!;

  const renderer = new THREE.WebGLRenderer({ antialias: true, powerPreference: "high-performance" });
  renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.5));
  renderer.shadowMap.enabled = true;
  renderer.shadowMap.type = THREE.PCFShadowMap;
  canvasHost.appendChild(renderer.domElement);

  const scene = new THREE.Scene();
  scene.background = new THREE.Color("#dfe9f2");
  scene.fog = new THREE.Fog("#dfe9f2", 55, 95);
  const camera = new THREE.PerspectiveCamera(42, 1, 0.1, 160);

  scene.add(new THREE.HemisphereLight("#fff6e8", "#8fa3b8", 1.05));
  const sun = new THREE.DirectionalLight("#fff1d6", 1.9);
  sun.position.set(14, 24, 10);
  sun.castShadow = true;
  sun.shadow.mapSize.set(1536, 1536);
  sun.shadow.camera.left = -24;
  sun.shadow.camera.right = 24;
  sun.shadow.camera.top = 20;
  sun.shadow.camera.bottom = -20;
  sun.shadow.bias = -0.0004;
  scene.add(sun);
  const fill = new THREE.DirectionalLight("#cfe4ff", 0.45);
  fill.position.set(-12, 16, -8);
  scene.add(fill);

  const { leds, foosball, pongBall } = buildStaticScene(scene);
  const selectionRing = new THREE.Mesh(
    new THREE.RingGeometry(0.52, 0.66, 40),
    new THREE.MeshBasicMaterial({ color: "#2563eb", transparent: true, opacity: 0.9, side: THREE.DoubleSide })
  );
  selectionRing.rotation.x = -Math.PI / 2;
  selectionRing.position.y = 0.045;
  selectionRing.visible = false;
  scene.add(selectionRing);
  const dynamicGroup = new THREE.Group();
  scene.add(dynamicGroup);

  let data = initial;
  let agents: AgentFigure[] = [];
  let memberSignature = "";
  let selectedId: string | null = null;
  let freeLook = false;
  let active = true;
  let disposed = false;
  let raf = 0;
  let lastTime = performance.now();
  let elapsed = 0;
  let chatHash = "";

  // camera rig: spherical around a target that can follow a clicked agent
  const camTarget = new THREE.Vector3(0, 0.6, 0);
  const camGoal = new THREE.Vector3(0, 0.6, 0);
  let camYaw = 0;
  let camPitch = 0.92;
  let camRadius = 30;
  let camRadiusGoal = 30;

  function rebuildMembers(): void {
    for (const agent of agents) {
      dynamicGroup.remove(agent.group);
      const m = agent.card.material as THREE.SpriteMaterial;
      m.map?.dispose();
      m.dispose();
    }
    // clear dynamic desks too
    while (dynamicGroup.children.length) dynamicGroup.remove(dynamicGroup.children[0]);
    agents = data.members.map((member) => buildAgent(member));
    const workers = data.members.filter((m) => !m.isOrchestrator);
    const desks = deskPositions(workers.length);
    workers.forEach((member, i) => {
      deskSet(dynamicGroup, desks[i].x, desks[i].z, member.color);
    });
    agents.forEach((agent, i) => {
      const start = agent.member.isOrchestrator
        ? LEADER_SEAT.clone()
        : desks[Math.max(0, workers.findIndex((m) => m.id === agent.member.id))]?.clone().add(new THREE.Vector3(-0.12, 0, 0.95))
          || new THREE.Vector3(i * 1.4 - 3, 0, 8.6);
      agent.pos.copy(start);
      agent.target.copy(start);
      agent.group.position.copy(start);
      agent.idleSlot = i;
      agent.idleUntil = elapsed + 6 + i * 3.7;
      dynamicGroup.add(agent.group);
    });
    memberSignature = data.members.map((m) => m.id).join(",");
  }

  function deskSeat(agent: AgentFigure): { pos: THREE.Vector3; yaw: number } {
    if (agent.member.isOrchestrator) return { pos: LEADER_SEAT.clone(), yaw: Math.PI };
    const workers = data.members.filter((m) => !m.isOrchestrator);
    const idx = Math.max(0, workers.findIndex((m) => m.id === agent.member.id));
    const desk = deskPositions(workers.length)[idx] || new THREE.Vector3(0, 0, 0);
    return { pos: desk.clone().add(new THREE.Vector3(-0.12, 0, 0.95)), yaw: Math.PI };
  }

  function meetingSeat(agent: AgentFigure): { pos: THREE.Vector3; yaw: number } {
    const idx = Math.max(0, data.members.findIndex((m) => m.id === agent.member.id));
    const n = Math.max(1, data.members.length);
    const a = (idx / n) * Math.PI * 2 + 0.39;
    return {
      pos: new THREE.Vector3(
        MEETING_CENTER.x + Math.cos(a) * 2.25, 0, MEETING_CENTER.z + Math.sin(a) * 2.25
      ),
      yaw: Math.atan2(MEETING_CENTER.x - (MEETING_CENTER.x + Math.cos(a) * 2.25),
        MEETING_CENTER.z - (MEETING_CENTER.z + Math.sin(a) * 2.25)),
    };
  }

  // Idle rotation: ping pong pair, foosball pair, sofa pair, then wander.
  function idleSpot(agent: AgentFigure, idleIndex: number): { pos: THREE.Vector3; yaw: number; pose: Pose } {
    if (idleIndex === 0) return { pos: new THREE.Vector3(PINGPONG.x - 2.15, 0, PINGPONG.z), yaw: Math.PI / 2, pose: "play" };
    if (idleIndex === 1) return { pos: new THREE.Vector3(PINGPONG.x + 2.15, 0, PINGPONG.z), yaw: -Math.PI / 2, pose: "play" };
    if (idleIndex === 2) return { pos: new THREE.Vector3(FOOSBALL.x - 0.4, 0, FOOSBALL.z + 1.35), yaw: Math.PI, pose: "play" };
    if (idleIndex === 3) return { pos: new THREE.Vector3(FOOSBALL.x + 0.4, 0, FOOSBALL.z - 1.35), yaw: 0, pose: "play" };
    if (idleIndex === 4) return { pos: SOFA_SEATS[0].clone(), yaw: Math.PI, pose: "sit" };
    if (idleIndex === 5) return { pos: SOFA_SEATS[1].clone(), yaw: Math.PI, pose: "sit" };
    const point = WANDER_POINTS[(agent.idleSlot + idleIndex) % WANDER_POINTS.length];
    return { pos: point.clone(), yaw: agent.facing, pose: "stand" };
  }

  function assignTargets(): void {
    const idleAgents = agents.filter(
      (a) => !data.meeting && a.member.status !== "working"
    );
    agents.forEach((agent) => {
      let spot: { pos: THREE.Vector3; yaw: number; pose: Pose };
      if (data.meeting) {
        const seat = meetingSeat(agent);
        spot = { ...seat, pose: "sit" };
      } else if (agent.member.status === "working") {
        const seat = deskSeat(agent);
        spot = { ...seat, pose: "sit" };
      } else {
        const idleIndex = idleAgents.indexOf(agent);
        spot = idleSpot(agent, idleIndex);
        if (elapsed > agent.idleUntil && spot.pose === "stand") {
          agent.idleSlot += 1;
          agent.idleUntil = elapsed + 9 + (agent.phase % 5);
        }
      }
      const moved = agent.target.distanceTo(spot.pos) > 0.05;
      agent.target.copy(spot.pos);
      agent.seatYaw = spot.yaw;
      agent.pose = spot.pose;
      if (moved) {
        // route through the central aisle so agents do not cut through desks
        const aisle = new THREE.Vector3(
          THREE.MathUtils.clamp((agent.pos.x + spot.pos.x) / 2, -9.6, 6.2),
          0,
          agent.pos.z > 2 || spot.pos.z > 2 ? 8.9 : -2.1
        );
        agent.path = agent.pos.distanceTo(spot.pos) > 5 ? [aisle, spot.pos.clone()] : [spot.pos.clone()];
      }
    });
  }

  function animateAgent(agent: AgentFigure, dt: number): void {
    const next = agent.path[0];
    let walking = false;
    if (next) {
      const delta = next.clone().sub(agent.pos);
      delta.y = 0;
      const dist = delta.length();
      if (dist < 0.08) {
        agent.path.shift();
      } else {
        walking = true;
        const step = Math.min(dist, dt * 2.1);
        agent.pos.add(delta.normalize().multiplyScalar(step));
        const targetYaw = Math.atan2(delta.x, delta.z);
        let diff = targetYaw - agent.facing;
        while (diff > Math.PI) diff -= Math.PI * 2;
        while (diff < -Math.PI) diff += Math.PI * 2;
        agent.facing += diff * Math.min(1, dt * 8);
      }
    }
    if (!walking) {
      let diff = agent.seatYaw - agent.facing;
      while (diff > Math.PI) diff -= Math.PI * 2;
      while (diff < -Math.PI) diff += Math.PI * 2;
      agent.facing += diff * Math.min(1, dt * 5);
    }
    agent.phase += dt * (walking ? 9 : 2.2);
    const swing = walking ? Math.sin(agent.phase) * 0.65 : 0;
    const sitting = !walking && agent.pose === "sit";
    const playing = !walking && agent.pose === "play";
    agent.paddle.visible = playing && Math.abs(agent.pos.z - PINGPONG.z) < 0.4;
    agent.body.position.y = sitting ? -0.34 : walking ? Math.abs(Math.sin(agent.phase)) * 0.07 : Math.sin(agent.phase) * 0.015;
    agent.legL.rotation.x = sitting ? -1.35 : swing;
    agent.legR.rotation.x = sitting ? -1.35 : -swing;
    if (playing) {
      agent.armR.rotation.x = -0.9 + Math.sin(elapsed * 5.2 + agent.phase) * 0.55;
      agent.armL.rotation.x = -0.55 + Math.cos(elapsed * 5.2 + agent.phase) * 0.3;
    } else if (sitting) {
      agent.armL.rotation.x = -0.85 + Math.sin(elapsed * 7 + agent.phase) * 0.06;
      agent.armR.rotation.x = -0.85 + Math.cos(elapsed * 7.6 + agent.phase) * 0.06;
    } else {
      agent.armL.rotation.x = -swing * 0.8;
      agent.armR.rotation.x = swing * 0.8;
    }
    agent.group.position.copy(agent.pos);
    agent.group.rotation.y = agent.facing;
  }

  function resize(): void {
    const w = canvasHost.clientWidth || 800;
    const h = canvasHost.clientHeight || 600;
    renderer.setSize(w, h, false);
    camera.aspect = w / h;
    camera.updateProjectionMatrix();
  }
  const resizeObserver = new ResizeObserver(resize);
  resizeObserver.observe(canvasHost);
  resize();

  function frame(now: number): void {
    if (disposed) return;
    raf = requestAnimationFrame(frame);
    const dt = Math.min(0.05, (now - lastTime) / 1000);
    lastTime = now;
    if (!active || document.hidden) return;
    elapsed += dt;
    assignTargets();
    for (const agent of agents) animateAgent(agent, dt);
    // server LEDs blink, games move only while someone is playing
    leds.forEach((led, i) => {
      const m = led.material as THREE.MeshStandardMaterial;
      m.emissiveIntensity = 0.7 + (Math.sin(elapsed * 3 + i * 1.7) > 0 ? 1.3 : 0.1);
    });
    const pongPlayers = agents.filter((a) => a.pose === "play" && a.path.length === 0
      && Math.abs(a.pos.z - PINGPONG.z) < 0.4).length;
    if (pongPlayers >= 2) {
      const t = (Math.sin(elapsed * 2.6) + 1) / 2;
      pongBall.position.set(
        PINGPONG.x - 1.7 + t * 3.4,
        1.02 + Math.sin(t * Math.PI) * 0.42,
        PINGPONG.z + Math.sin(elapsed * 1.3) * 0.35
      );
      pongBall.visible = true;
    } else {
      pongBall.position.set(PINGPONG.x + 0.9, 0.95, PINGPONG.z + 0.4);
    }
    const foosPlayers = agents.filter((a) => a.pose === "play" && a.path.length === 0
      && Math.abs(a.pos.x - FOOSBALL.x) < 1.6 && Math.abs(a.pos.z - FOOSBALL.z) < 1.8).length;
    if (foosPlayers >= 2) {
      foosball.ballMesh.position.set(
        FOOSBALL.x + Math.sin(elapsed * 2.1) * 1.0,
        1.08,
        FOOSBALL.z + Math.sin(elapsed * 3.4) * 0.42
      );
      foosball.rods.forEach((rod, i) => {
        // rods only spin around their own axis (z); the mini players
        // swing with them, no seesaw tilt and no sliding
        rod.rotation.z = Math.sin(elapsed * 4.4 + i * 1.3) * 0.85;
      });
    }
    // camera: while an agent panel is open the camera follows that
    // agent wherever they walk; the ring under them uses their color
    const selected = agents.find((a) => a.member.id === selectedId);
    if (selected) {
      camGoal.copy(selected.pos).add(new THREE.Vector3(0, 1.1, 0));
      selectionRing.visible = true;
      selectionRing.position.set(selected.pos.x, 0.045, selected.pos.z);
      (selectionRing.material as THREE.MeshBasicMaterial).color.set(selected.member.color);
      const pulse = 1 + Math.sin(elapsed * 3.2) * 0.07;
      selectionRing.scale.set(pulse, pulse, 1);
    } else {
      selectionRing.visible = false;
    }
    camTarget.lerp(camGoal, Math.min(1, dt * 3.2));
    camRadius += (camRadiusGoal - camRadius) * Math.min(1, dt * 3.2);
    camera.position.set(
      camTarget.x + Math.sin(camYaw) * Math.sin(camPitch) * camRadius,
      camTarget.y + Math.cos(camPitch) * camRadius,
      camTarget.z + Math.cos(camYaw) * Math.sin(camPitch) * camRadius
    );
    camera.lookAt(camTarget);
    renderer.render(scene, camera);
  }
  raf = requestAnimationFrame(frame);

  // ------------------------------------------------------------ interaction
  const raycaster = new THREE.Raycaster();
  const pointer = new THREE.Vector2();
  let dragStart: { x: number; y: number; yaw: number; pitch: number; moved: boolean } | null = null;

  renderer.domElement.addEventListener("pointerdown", (e) => {
    dragStart = { x: e.clientX, y: e.clientY, yaw: camYaw, pitch: camPitch, moved: false };
  });
  renderer.domElement.addEventListener("pointermove", (e) => {
    if (!dragStart || !freeLook) return;
    const dx = e.clientX - dragStart.x;
    const dy = e.clientY - dragStart.y;
    if (Math.abs(dx) + Math.abs(dy) > 4) dragStart.moved = true;
    camYaw = dragStart.yaw - dx * 0.005;
    camPitch = THREE.MathUtils.clamp(dragStart.pitch - dy * 0.004, 0.25, 1.35);
  });
  renderer.domElement.addEventListener("pointerup", (e) => {
    const wasDrag = dragStart?.moved;
    dragStart = null;
    if (wasDrag) return;
    const rect = renderer.domElement.getBoundingClientRect();
    pointer.set(((e.clientX - rect.left) / rect.width) * 2 - 1, -((e.clientY - rect.top) / rect.height) * 2 + 1);
    raycaster.setFromCamera(pointer, camera);
    const hits = raycaster.intersectObjects(agents.map((a) => a.group), true);
    const hit = hits.find((h) => h.object.userData.memberId);
    if (hit) selectAgent(hit.object.userData.memberId as string);
    else if (selectedId) selectAgent(null);
  });
  renderer.domElement.addEventListener("wheel", (e) => {
    if (!freeLook) return;
    e.preventDefault();
    camRadiusGoal = THREE.MathUtils.clamp(camRadiusGoal + Math.sign(e.deltaY) * 2.4, 9, 46);
  }, { passive: false });

  function statusLabel(status: OfficeStatus): string {
    const l = data.labels;
    return status === "working" ? l.statusWorking
      : status === "attention" ? l.statusAttention
      : status === "offline" ? l.statusOffline
      : l.statusIdle;
  }

  function selectAgent(id: string | null): void {
    selectedId = id;
    privateNote.textContent = "";
    if (!id) {
      agentPanel.hidden = true;
      stopPrivatePolling();
      camYaw = 0;
      camPitch = 0.92;
      camGoal.set(0, 0.6, 0);
      camRadiusGoal = 30;
      return;
    }
    camRadiusGoal = 10.5;
    refreshAgentPanel();
  }

  function refreshAgentPanel(): void {
    const agent = agents.find((a) => a.member.id === selectedId);
    if (!agent) {
      agentPanel.hidden = true;
      return;
    }
    const l = data.labels;
    agentPanel.hidden = false;
    container.querySelector<HTMLElement>(".office-dot")!.style.background = STATUS_COLORS[agent.member.status];
    container.querySelector<HTMLElement>("[data-office-agent-name]")!.textContent = agent.member.name;
    container.querySelector<HTMLElement>("[data-office-agent-role]")!.textContent = agent.member.role || "—";
    container.querySelector<HTMLElement>("[data-office-agent-status]")!.textContent = statusLabel(agent.member.status);
    container.querySelector<HTMLElement>("[data-office-agent-task]")!.textContent =
      agent.member.activeTask ? `${l.activeTask}: ${agent.member.activeTask}` : l.noActiveTask;
    renderPrivateHistory(agent);
    privateInput.placeholder = l.messageAgent;
    container.querySelector<HTMLButtonElement>("[data-office-private-send]")!.textContent = l.send;
    privateInput.disabled = !agent.member.accountId;
  }

  function refreshChrome(): void {
    const l = data.labels;
    titleEl.textContent = data.teamName ? `${l.title} · ${data.teamName}` : l.title;
    freeLookBtn.innerHTML = ICO.orbit;
    freeLookBtn.title = l.freeLook;
    freeLookBtn.setAttribute("aria-label", l.freeLook);
    freeLookBtn.classList.toggle("active", freeLook);
    teamChatBtn.innerHTML = ICO.messages;
    teamChatBtn.title = l.teamChat;
    teamChatBtn.setAttribute("aria-label", l.teamChat);
    teamChatBtn.classList.toggle("active", !chatPanel.hidden);
    container.querySelector<HTMLElement>("[data-office-chat-title]")!.textContent = l.teamChat;
    teamInput.placeholder = l.messageTeam;
    container.querySelector<HTMLButtonElement>("[data-office-team-send]")!.textContent = l.send;
    emptyEl.hidden = data.members.length > 0;
    emptyEl.textContent = l.noTeam;
    const hash = data.messages.map((m) => m.id).join(",");
    if (hash !== chatHash) {
      chatHash = hash;
      chatList.innerHTML = data.messages.length
        ? data.messages.slice(-30).map((m) =>
            `<div class="office-bubble-row ${m.mine ? "mine" : ""}">
               <div class="office-bubble" style="--bubble-color:${escHtml(m.color)}">
                 ${m.mine ? "" : `<strong class="office-bubble-name">${escHtml(m.senderName)}</strong>`}
                 <div class="team-markdown">${renderMarkdown(m.content.slice(0, 4000))}</div>
               </div>
             </div>`
          ).join("")
        : `<div class="office-chat-empty">${escHtml(l.noMessages)}</div>`;
      chatList.scrollTop = chatList.scrollHeight;
    }
  }

  freeLookBtn.addEventListener("click", () => {
    freeLook = !freeLook;
    if (!freeLook) {
      camYaw = 0;
      camPitch = 0.92;
      if (!selectedId) {
        camGoal.set(0, 0.6, 0);
        camRadiusGoal = 30;
      }
    }
    refreshChrome();
  });
  teamChatBtn.addEventListener("click", () => {
    chatPanel.hidden = !chatPanel.hidden;
    refreshChrome();
  });
  container.querySelector("[data-office-close-chat]")!.addEventListener("click", () => {
    chatPanel.hidden = true;
    refreshChrome();
  });
  container.querySelector("[data-office-close-agent]")!.addEventListener("click", () => selectAgent(null));

  async function sendTeam(): Promise<void> {
    const text = teamInput.value.trim();
    if (!text) return;
    teamInput.value = "";
    await callbacks.onSendTeam(text);
  }
  container.querySelector("[data-office-team-send]")!.addEventListener("click", () => void sendTeam());
  teamInput.addEventListener("keydown", (e) => {
    if (e.key === "Enter") void sendTeam();
  });

  // Private chat history per agent for this page session, plus a
  // bounded reply poll that stops on close/dispose/timeout.
  const privateHistory = new Map<string, Array<{ mine: boolean; text: string }>>();
  let privatePollTimer: ReturnType<typeof setInterval> | null = null;

  function stopPrivatePolling(): void {
    if (privatePollTimer) clearInterval(privatePollTimer);
    privatePollTimer = null;
  }

  function renderPrivateHistory(agent: AgentFigure): void {
    const history = privateHistory.get(agent.member.id) || [];
    privateList.innerHTML = history.map((m) =>
      `<div class="office-bubble-row ${m.mine ? "mine" : ""}">
         <div class="office-bubble" style="--bubble-color:${escHtml(agent.member.color)}">
           <div class="team-markdown">${renderMarkdown(m.text.slice(0, 4000))}</div>
         </div>
       </div>`
    ).join("");
    privateList.scrollTop = privateList.scrollHeight;
  }

  async function sendPrivate(): Promise<void> {
    const agent = agents.find((a) => a.member.id === selectedId);
    const text = privateInput.value.trim();
    if (!agent?.member.accountId || !text) return;
    const accountId = agent.member.accountId;
    privateInput.value = "";
    const history = privateHistory.get(agent.member.id) || [];
    history.push({ mine: true, text });
    privateHistory.set(agent.member.id, history);
    renderPrivateHistory(agent);
    // Baseline first so an old reply is never shown as the new one.
    const baseline = (await callbacks.onReadPrivate(accountId)).text;
    const res = await callbacks.onSendPrivate(accountId, text);
    if (!res.ok) {
      privateNote.textContent = `${data.labels.failed}${res.error ? `: ${res.error}` : ""}`;
      return;
    }
    privateNote.textContent = data.labels.waitingReply;
    stopPrivatePolling();
    let lastSeen = "";
    let stablePolls = 0;
    let polls = 0;
    privatePollTimer = setInterval(() => {
      void (async () => {
        polls += 1;
        const reply = (await callbacks.onReadPrivate(accountId)).text;
        if (reply && reply !== baseline) {
          if (reply === lastSeen) {
            stablePolls += 1;
          } else {
            lastSeen = reply;
            stablePolls = 0;
            const current = privateHistory.get(agent.member.id) || [];
            const last = current[current.length - 1];
            if (last && !last.mine) last.text = reply;
            else current.push({ mine: false, text: reply });
            privateHistory.set(agent.member.id, current);
            if (selectedId === agent.member.id) renderPrivateHistory(agent);
          }
          if (stablePolls >= 1) {
            stopPrivatePolling();
            privateNote.textContent = data.labels.sent;
            return;
          }
        }
        if (polls >= 36) {
          stopPrivatePolling();
          privateNote.textContent = lastSeen ? data.labels.sent : data.labels.waitingReply;
        }
      })();
    }, 2500);
  }
  container.querySelector("[data-office-private-send]")!.addEventListener("click", () => void sendPrivate());
  privateInput.addEventListener("keydown", (e) => {
    if (e.key === "Enter") void sendPrivate();
  });

  rebuildMembers();
  refreshChrome();

  return {
    update(next: OfficeData): void {
      data = next;
      if (next.members.map((m) => m.id).join(",") !== memberSignature) {
        rebuildMembers();
      } else {
        agents.forEach((agent) => {
          const fresh = next.members.find((m) => m.id === agent.member.id);
          if (fresh) {
            agent.member = fresh;
            refreshCard(agent);
          }
        });
      }
      refreshChrome();
      if (selectedId) refreshAgentPanel();
    },
    setActive(next: boolean): void {
      active = next;
      lastTime = performance.now();
    },
    dispose(): void {
      disposed = true;
      stopPrivatePolling();
      cancelAnimationFrame(raf);
      resizeObserver.disconnect();
      scene.traverse((obj) => {
        const mesh = obj as THREE.Mesh;
        if (mesh.geometry && mesh.geometry !== unitBox && mesh.geometry !== unitCyl && mesh.geometry !== unitSphere)
          mesh.geometry.dispose();
        const material = (mesh as THREE.Mesh).material as THREE.Material | undefined;
        if (material && ![...materialCache.values()].includes(material as THREE.MeshStandardMaterial))
          material.dispose();
      });
      renderer.dispose();
      container.innerHTML = "";
    },
  };
}
