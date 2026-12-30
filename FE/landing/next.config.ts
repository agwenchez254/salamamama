import path from "node:path";
import type { NextConfig } from "next";

// Static export: the landing page needs no server. `next build` writes ./out, ready for any static host.
const config: NextConfig = {
  output: "export",
  images: { unoptimized: true },
  reactStrictMode: true,
  turbopack: { root: path.resolve(__dirname) },
};

export default config;
