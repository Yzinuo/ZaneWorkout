// Slice the Nano Banana master icon into Android legacy, round, and transparent adaptive foreground mipmaps.
import sharp from 'sharp'
import {mkdir} from 'node:fs/promises'
import {fileURLToPath} from 'node:url'
process.chdir(fileURLToPath(new URL('.', import.meta.url)))

const master = process.argv[2]
if (!master) throw new Error('Pass master icon path as argv[2]')
const resDir = '../android/app/src/main/res'
// Match CREAM STUDIO #FAF7EE canvas seamlessly
const TARGET_BG = {r: 250, g: 247, b: 238, alpha: 1}

const {data, info} = await sharp(master).ensureAlpha().raw().toBuffer({resolveWithObject: true})
const bgR = data[0], bgG = data[1], bgB = data[2]
console.log('Master:', info.width, 'x', info.height, 'sampled corner RGB:', [bgR, bgG, bgB])

// Extract clean anti-aliased transparent foreground by removing uniform studio backdrop
const fgRaw = Buffer.alloc(data.length)
let minX = info.width, minY = info.height, maxX = 0, maxY = 0
for (let y = 0; y < info.height; y++) {
  for (let x = 0; x < info.width; x++) {
    const i = (y * info.width + x) * 4
    const r = data[i], g = data[i + 1], b = data[i + 2]
    const dist = Math.hypot(r - bgR, g - bgG, b - bgB)
    if (dist <= 16) {
      fgRaw[i] = 0; fgRaw[i + 1] = 0; fgRaw[i + 2] = 0; fgRaw[i + 3] = 0
    } else if (dist >= 60) {
      fgRaw[i] = r; fgRaw[i + 1] = g; fgRaw[i + 2] = b; fgRaw[i + 3] = 255
      if (x < minX) minX = x; if (x > maxX) maxX = x
      if (y < minY) minY = y; if (y > maxY) maxY = y
    } else {
      const a = (dist - 16) / (60 - 16)
      // Un-premultiply backdrop spill so semi-transparent edges stay dark & crisp
      fgRaw[i] = Math.max(0, Math.min(255, Math.round((r - bgR * (1 - a)) / a)))
      fgRaw[i + 1] = Math.max(0, Math.min(255, Math.round((g - bgG * (1 - a)) / a)))
      fgRaw[i + 2] = Math.max(0, Math.min(255, Math.round((b - bgB * (1 - a)) / a)))
      fgRaw[i + 3] = Math.round(a * 255)
    }
  }
}

// Crop tightly around the Z glyph (with tiny 4px safety pad) for exact proportional scaling
const pad = 4
const left = Math.max(0, minX - pad)
const top = Math.max(0, minY - pad)
const width = Math.min(info.width - left, maxX - minX + 1 + pad * 2)
const height = Math.min(info.height - top, maxY - minY + 1 + pad * 2)
console.log('Extracted glyph bounds:', {left, top, width, height})

const glyphPng = await sharp(fgRaw, {raw: {width: info.width, height: info.height, channels: 4}})
  .extract({left, top, width, height})
  .png()
  .toBuffer()

async function composeCentered(canvasSize, glyphHeightRatio, transparentBg = false) {
  const targetH = Math.round(canvasSize * glyphHeightRatio)
  const targetW = Math.round(targetH * (width / height))
  const resized = await sharp(glyphPng)
    .resize(targetW, targetH, {fit: 'contain', kernel: sharp.kernel.lanczos3})
    .png()
    .toBuffer()
  const background = transparentBg ? {r: 0, g: 0, b: 0, alpha: 0} : TARGET_BG
  return sharp({create: {width: canvasSize, height: canvasSize, channels: 4, background}})
    .composite([{input: resized, gravity: 'center'}])
    .png()
    .toBuffer()
}

const legacySizes = [['mdpi', 48], ['hdpi', 72], ['xhdpi', 96], ['xxhdpi', 144], ['xxxhdpi', 192]]
const fgSizes = [['mdpi', 108], ['hdpi', 162], ['xhdpi', 216], ['xxhdpi', 324], ['xxxhdpi', 432]]

// Legacy square & round icons: bold 58% height on #FAF7EE
for (const [bucket, size] of legacySizes) {
  const dir = `${resDir}/mipmap-${bucket}`
  await mkdir(dir, {recursive: true})
  const square = await composeCentered(size, 0.58, false)
  await sharp(square).toFile(`${dir}/ic_launcher.png`)
  const circleSvg = Buffer.from(`<svg width="${size}" height="${size}"><circle cx="${size / 2}" cy="${size / 2}" r="${size / 2}" fill="white"/></svg>`)
  await sharp(square)
    .composite([{input: circleSvg, blend: 'dest-in'}])
    .png()
    .toFile(`${dir}/ic_launcher_round.png`)
}

// Adaptive foreground (108dp canvas; safe zone is 66dp = 61%): 44% of 108dp = 47.5dp (~72% of visible circle)
for (const [bucket, size] of fgSizes) {
  const dir = `${resDir}/mipmap-${bucket}`
  await mkdir(dir, {recursive: true})
  const fg = await composeCentered(size, 0.44, true)
  await sharp(fg).toFile(`${dir}/ic_launcher_foreground.png`)
}

// Clean 1024x1024 reference master on exact #FAF7EE
await mkdir('output', {recursive: true})
const masterOut = await composeCentered(1024, 0.54, false)
await sharp(masterOut).toFile('output/app_icon_1024.png')
console.log('Generated all CREAM STUDIO Dumbbell-Z launcher icons + output/app_icon_1024.png')
