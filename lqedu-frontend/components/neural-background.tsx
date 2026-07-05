"use client";

import { useEffect, useRef } from "react";

interface Node {
  x: number;
  y: number;
  vx: number;
  vy: number;
  radius: number;
  pulse: number;
  pulseSpeed: number;
}

interface Pulse {
  from: Node;
  to: Node;
  progress: number;
  speed: number;
}

const NODE_COUNT = 70;
const CONNECTION_DIST = 200;
const MAX_PULSES = 22;

function createNodes(w: number, h: number): Node[] {
  const nodes: Node[] = [];
  for (let i = 0; i < NODE_COUNT; i++) {
    nodes.push({
      x: Math.random() * w,
      y: Math.random() * h,
      vx: (Math.random() - 0.5) * 0.3,
      vy: (Math.random() - 0.5) * 0.3,
      radius: 1.5 + Math.random() * 2.5,
      pulse: Math.random() * Math.PI * 2,
      pulseSpeed: 0.006 + Math.random() * 0.018,
    });
  }
  return nodes;
}

function resolveColors() {
  const isDark = document.documentElement.classList.contains("dark");
  return {
    node: isDark ? "rgba(110, 200, 220, 0.9)" : "rgba(40, 140, 175, 0.55)",
    connection: isDark ? "rgba(90, 180, 205, 0.13)" : "rgba(50, 150, 185, 0.09)",
    pulse: isDark ? "rgba(140, 220, 240, 0.7)" : "rgba(60, 170, 210, 0.45)",
  };
}

export function NeuralBackground() {
  const canvasRef = useRef<HTMLCanvasElement>(null);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;

    const ctx = canvas.getContext("2d");
    if (!ctx) return;

    let nodes: Node[] = [];
    let pulses: Pulse[] = [];
    let animFrame = 0;
    let colors = resolveColors();

    function sizeCanvas() {
      const dpr = window.devicePixelRatio || 1;
      canvas!.width = window.innerWidth * dpr;
      canvas!.height = window.innerHeight * dpr;
      canvas!.style.width = `${window.innerWidth}px`;
      canvas!.style.height = `${window.innerHeight}px`;
      ctx!.scale(dpr, dpr);
      nodes = createNodes(window.innerWidth, window.innerHeight);
      pulses = [];
    }

    sizeCanvas();

    function spawnPulse() {
      if (pulses.length >= MAX_PULSES) return;
      const a = nodes[Math.floor(Math.random() * nodes.length)];
      const b = nodes[Math.floor(Math.random() * nodes.length)];
      if (a === b) return;
      const dx = b.x - a.x;
      const dy = b.y - a.y;
      if (Math.sqrt(dx * dx + dy * dy) > CONNECTION_DIST * 1.2) return;
      pulses.push({
        from: a,
        to: b,
        progress: 0,
        speed: 0.003 + Math.random() * 0.007,
      });
    }

    const pulseInterval = setInterval(spawnPulse, 380);

    // Re-check theme colors periodically
    const themeObserver = new MutationObserver(() => {
      colors = resolveColors();
    });
    themeObserver.observe(document.documentElement, { attributes: true, attributeFilter: ["class"] });

    window.addEventListener("resize", sizeCanvas);

    function animate() {
      const w = window.innerWidth;
      const h = window.innerHeight;

      ctx!.clearRect(0, 0, w, h);

      for (const node of nodes) {
        node.x += node.vx;
        node.y += node.vy;
        node.pulse += node.pulseSpeed;

        if (node.x < -30) node.x = w + 30;
        if (node.x > w + 30) node.x = -30;
        if (node.y < -30) node.y = h + 30;
        if (node.y > h + 30) node.y = -30;
      }

      // Connections
      for (let i = 0; i < nodes.length; i++) {
        for (let j = i + 1; j < nodes.length; j++) {
          const dx = nodes[i].x - nodes[j].x;
          const dy = nodes[i].y - nodes[j].y;
          const dist = Math.sqrt(dx * dx + dy * dy);
          if (dist < CONNECTION_DIST) {
            const alpha = (1 - dist / CONNECTION_DIST) * 0.55;
            ctx!.beginPath();
            ctx!.moveTo(nodes[i].x, nodes[i].y);
            ctx!.lineTo(nodes[j].x, nodes[j].y);
            ctx!.strokeStyle = colors.connection.replace(
              /[\d.]+\)$/,
              `${(parseFloat(colors.connection.match(/[\d.]+\)$/)![0]) * alpha).toFixed(3)})`
            );
            ctx!.lineWidth = 0.6;
            ctx!.stroke();
          }
        }
      }

      // Pulses
      pulses = pulses.filter((p) => p.progress < 1);
      for (const pulse of pulses) {
        pulse.progress += pulse.speed;
        const x = pulse.from.x + (pulse.to.x - pulse.from.x) * pulse.progress;
        const y = pulse.from.y + (pulse.to.y - pulse.from.y) * pulse.progress;
        const eased = Math.sin(pulse.progress * Math.PI);

        ctx!.beginPath();
        ctx!.arc(x, y, 3.5 * eased + 1, 0, Math.PI * 2);
        ctx!.fillStyle = colors.pulse;
        ctx!.fill();
      }

      // Nodes with glow
      for (const node of nodes) {
        const glowSize = (node.radius + Math.sin(node.pulse) * 1.5 + 2) * 4;
        const glow = ctx!.createRadialGradient(node.x, node.y, 0, node.x, node.y, glowSize);
        glow.addColorStop(0, colors.node);
        glow.addColorStop(1, "transparent");
        ctx!.beginPath();
        ctx!.arc(node.x, node.y, glowSize, 0, Math.PI * 2);
        ctx!.fillStyle = glow;
        ctx!.fill();

        ctx!.beginPath();
        ctx!.arc(node.x, node.y, node.radius, 0, Math.PI * 2);
        ctx!.fillStyle = colors.node;
        ctx!.fill();
      }

      animFrame = requestAnimationFrame(animate);
    }

    animFrame = requestAnimationFrame(animate);

    return () => {
      cancelAnimationFrame(animFrame);
      clearInterval(pulseInterval);
      themeObserver.disconnect();
      window.removeEventListener("resize", sizeCanvas);
    };
  }, []);

  return (
    <canvas
      ref={canvasRef}
      className="pointer-events-none fixed inset-0 z-0 block"
      aria-hidden="true"
    />
  );
}
