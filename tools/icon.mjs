// Slice the single generated master icon into Android legacy, round, and adaptive foreground mipmaps.
import sharp from 'sharp'
import {mkdir} from 'node:fs/promises'
import {fileURLToPath} from 'node:url'
process.chdir(fileURLToPath(new URL('.',import.meta.url)))

const master = process.argv[2]
if (!master) throw new Error('Pass master icon path as argv[2]')
const resDir = '../android/app/src/main/res'
const BG = {r: 24, g: 22, b: 20, alpha: 1} // #181614

// Inspect outer corner color so adaptive foreground background matches seamlessly
const raw = await sharp(master).ensureAlpha().raw().toBuffer({resolveWithObject: true})
const corner = [raw.data[0], raw.data[1], raw.data[2]]
console.log('Master size:', raw.info.width, 'x', raw.info.height, 'corner RGB:', corner)

const legacySizes = [['mdpi', 48], ['hdpi', 72], ['xhdpi', 96], ['xxhdpi', 144], ['xxxhdpi', 192]]
const fgSizes = [['mdpi', 108], ['hdpi', 162], ['xhdpi', 216], ['xxhdpi', 324], ['xxxhdpi', 432]]

// Scale master slightly inward (0.86x) on solid bg so outer ticks sit safely inside 66% adaptive mask
async function makePadded(size, scale = 0.88) {
  const inner = Math.round(size * scale)
  const resized = await sharp(master).resize(inner, inner, {fit: 'cover'}).toBuffer()
  const bg = {r: corner[0], g: corner[1], b: corner[2], alpha: 1}
  return sharp({create: {width: size, height: size, channels: 4, background: bg}})
    .composite([{input: resized, gravity: 'center'}])
    .png()
    .toBuffer()
}

for (const [bucket, size] of legacySizes) {
  const dir = `${resDir}/mipmap-${bucket}`
  await mkdir(dir, {recursive: true})
  const square = await makePadded(size, 1.0)
  await sharp(square).toFile(`${dir}/ic_launcher.png`)
  const circleSvg = Buffer.from(`<svg width="${size}" height="${size}"><circle cx="${size/2}" cy="${size/2}" r="${size/2}" fill="white"/></svg>`)
  await sharp(square)
    .composite([{input: circleSvg, blend: 'dest-in'}])
    .png()
    .toFile(`${dir}/ic_launcher_round.png`)
}

for (const [bucket, size] of fgSizes) {
  const dir = `${resDir}/mipmap-${bucket}`
  await mkdir(dir, {recursive: true})
  const fg = await makePadded(size, 0.82)
  await sharp(fg).toFile(`${dir}/ic_launcher_foreground.png`)
}

// Also save a clean 1024x1024 PNG copy in tools/output for reference
await mkdir('output', {recursive: true})
await sharp(master).resize(1024, 1024, {fit: 'cover'}).png().toFile('output/app_icon_1024.png')
console.log('Generated all launcher mipmaps (mdpi..xxxhdpi) + adaptive foregrounds + output/app_icon_1024.png')
