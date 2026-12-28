// Automated 3D clipping & skinning-quality regression test for shipped mobile rig GLBs.
// Compares REST pose vs PEAK motion across representative multi-joint exercises, measuring:
// 1. Outward-facing bone-through-prime protrusions (filtering to outward muscle normals).
// 2. Motion-induced clipping delta (PEAK - REST) caused by LBS radial collapse & rigid bone piercing.
// 3. Background low-poly muscle poke-through over highlighted prime muscles.
import {NodeIO} from '@gltf-transform/core'
import {ALL_EXTENSIONS} from '@gltf-transform/extensions'
import codec from 'draco3dgltf'
import {mat4, quat, vec3} from 'gl-matrix'
import {readFile} from 'node:fs/promises'
import {fileURLToPath} from 'node:url'
import assert from 'node:assert/strict'

process.chdir(fileURLToPath(new URL('.', import.meta.url)))

const io = new NodeIO()
  .registerExtensions(ALL_EXTENSIONS)
  .registerDependencies({'draco3d.decoder': await codec.createDecoderModule()})

const exercises = JSON.parse(await readFile('output/exercises_v1.json'))
const SAMPLE_FIGS = ['FIG.001', 'FIG.002', 'FIG.003', 'FIG.015', 'FIG.020', 'FIG.033', 'FIG.038']

function sampleClipTransforms(doc, clipName, timeSec) {
  const root = doc.getRoot()
  const anim = root.listAnimations().find(a => a.getName() === clipName)
  assert(anim, `Missing clip ${clipName}`)
  const map = new Map()
  for (const ch of anim.listChannels()) {
    const node = ch.getTargetNode()
    const path = ch.getTargetPath()
    const sampler = ch.getSampler()
    const times = sampler.getInput().getArray()
    const out = sampler.getOutput()
    let hi = 0
    while (hi < times.length - 1 && times[hi] < timeSec) hi++
    const lo = Math.max(0, hi - 1)
    const span = times[hi] - times[lo]
    const alpha = span > 1e-6 ? Math.max(0, Math.min(1, (timeSec - times[lo]) / span)) : 0
    const a = out.getElement(lo, [])
    const b = out.getElement(hi, [])
    const val = path === 'rotation' ? quat.slerp([], a, b, alpha) : vec3.lerp([], a, b, alpha)
    if (!map.has(node)) map.set(node, {t: [0, 0, 0], r: [0, 0, 0, 1], s: [1, 1, 1]})
    const entry = map.get(node)
    if (path === 'translation') entry.t = val
    else if (path === 'rotation') entry.r = val
    else if (path === 'scale') entry.s = val
  }
  const mats = new Map()
  for (const [node, tr] of map) {
    mats.set(node, mat4.fromRotationTranslationScale([], tr.r, tr.t, tr.s))
  }
  return mats
}

function evalMesh(node, jointMats) {
  const skin = node.getSkin()
  const joints = skin ? skin.listJoints() : null
  const ibm = skin ? skin.getInverseBindMatrices() : null
  const prim = node.getMesh().listPrimitives()[0]
  const pos = prim.getAttribute('POSITION')
  const nrm = prim.getAttribute('NORMAL')
  const jAttr = prim.getAttribute('JOINTS_0')
  const wAttr = prim.getAttribute('WEIGHTS_0')
  const N = pos.getCount()
  const outPos = new Float32Array(N * 3)
  const outNrm = new Float32Array(N * 3)
  const parentMat = !skin ? (jointMats.get(node.getParentNode()) || mat4.create()) : null

  const jointWorld = joints ? joints.map((j, idx) => {
    const jm = jointMats.get(j) || mat4.create()
    const inv = ibm ? ibm.getElement(idx, []) : mat4.create()
    return mat4.multiply([], jm, inv)
  }) : null

  const p = [0, 0, 0], n = [0, 0, 0], tmp = [0, 0, 0]
  let cx = 0, cy = 0, cz = 0
  let maxCollapse = 0
  let collapseSum = 0
  let blendVerts = 0

  for (let i = 0; i < N; i++) {
    pos.getElement(i, p)
    if (nrm) nrm.getElement(i, n)
    if (!skin) {
      vec3.transformMat4(tmp, p, parentMat)
      outPos[3 * i] = tmp[0]; outPos[3 * i + 1] = tmp[1]; outPos[3 * i + 2] = tmp[2]
      cx += tmp[0]; cy += tmp[1]; cz += tmp[2]
      if (nrm) {
        const nm = mat4.clone(parentMat); nm[12] = nm[13] = nm[14] = 0
        vec3.transformMat4(tmp, n, nm)
        vec3.normalize(tmp, tmp)
        outNrm[3 * i] = tmp[0]; outNrm[3 * i + 1] = tmp[1]; outNrm[3 * i + 2] = tmp[2]
      }
      continue
    }
    const ji = jAttr.getElement(i, [])
    const wi = wAttr.getElement(i, [])
    let sx = 0, sy = 0, sz = 0, nx = 0, ny = 0, nz = 0
    let maxW = 0
    for (let k = 0; k < 4; k++) {
      const w = wi[k]
      if (w <= 0) continue
      if (w > maxW) maxW = w
      const m = jointWorld[ji[k]]
      sx += w * (m[0] * p[0] + m[4] * p[1] + m[8] * p[2] + m[12])
      sy += w * (m[1] * p[0] + m[5] * p[1] + m[9] * p[2] + m[13])
      sz += w * (m[2] * p[0] + m[6] * p[1] + m[10] * p[2] + m[14])
      if (nrm) {
        nx += w * (m[0] * n[0] + m[4] * n[1] + m[8] * n[2])
        ny += w * (m[1] * n[0] + m[5] * n[1] + m[9] * n[2])
        nz += w * (m[2] * n[0] + m[6] * n[1] + m[10] * n[2])
      }
    }
    outPos[3 * i] = sx; outPos[3 * i + 1] = sy; outPos[3 * i + 2] = sz
    cx += sx; cy += sy; cz += sz
    const nl = Math.hypot(nx, ny, nz) || 1
    outNrm[3 * i] = nx / nl; outNrm[3 * i + 1] = ny / nl; outNrm[3 * i + 2] = nz / nl
    if (maxW < 0.85) {
      blendVerts++
      const c = 1 - Math.min(1, nl)
      collapseSum += c
      if (c > maxCollapse) maxCollapse = c
    }
  }
  const invN = 1 / Math.max(1, N)
  return {
    name: node.getName(),
    pos: outPos,
    nrm: outNrm,
    count: N,
    center: [cx * invN, cy * invN, cz * invN],
    blendVerts,
    meanCollapse: blendVerts ? collapseSum / blendVerts : 0,
    maxCollapse
  }
}

// Count bone vertices sticking outward past the skin-facing outer surface of a prime muscle.
// Distinguishes skin-facing outer muscle surfaces from bone-facing inner tendon faces by verifying
// the bone vertex lies farther along the muscle normal than the muscle surface AND the normal points
// away from the nearest underlying bone centroid (anatomically outward).
function measureOuterBoneClipping(primeMeshes, boneMeshes) {
  const cell = 1.0
  const key = (x, y, z) => `${Math.floor(x / cell)},${Math.floor(y / cell)},${Math.floor(z / cell)}`
  const grid = new Map()
  for (const pm of primeMeshes) {
    const [cx, cy, cz] = pm.center
    // Nearest bone center approximates the deep/inner direction for this muscle
    let nearBone = boneMeshes[0]?.center || [0, cy, cz]
    let nearD2 = Infinity
    for (const bm of boneMeshes) {
      const dx = cx - bm.center[0], dy = cy - bm.center[1], dz = cz - bm.center[2]
      const d2 = dx * dx + dy * dy + dz * dz
      if (d2 < nearD2) { nearD2 = d2; nearBone = bm.center }
    }
    const outDirX = cx - nearBone[0], outDirY = cy - nearBone[1], outDirZ = cz - nearBone[2]
    const outLen = Math.hypot(outDirX, outDirY, outDirZ) || 1
    const ox = outDirX / outLen, oy = outDirY / outLen, oz = outDirZ / outLen

    for (let i = 0; i < pm.count; i++) {
      const x = pm.pos[3 * i], y = pm.pos[3 * i + 1], z = pm.pos[3 * i + 2]
      const nx = pm.nrm[3 * i], ny = pm.nrm[3 * i + 1], nz = pm.nrm[3 * i + 2]
      // Must point away from BOTH muscle centroid AND underlying bone (true skin-facing outer face)
      const selfOut = (x - cx) * nx + (y - cy) * ny + (z - cz) * nz
      const boneOut = nx * ox + ny * oy + nz * oz
      if (selfOut <= 0.15 || boneOut <= 0.25) continue
      const k = key(x, y, z)
      let arr = grid.get(k)
      if (!arr) { arr = []; grid.set(k, arr) }
      arr.push(x, y, z, nx, ny, nz)
    }
  }
  let clipped = 0
  for (const bm of boneMeshes) {
    for (let i = 0; i < bm.count; i++) {
      const bx = bm.pos[3 * i], by = bm.pos[3 * i + 1], bz = bm.pos[3 * i + 2]
      const cx = Math.floor(bx / cell), cy = Math.floor(by / cell), cz = Math.floor(bz / cell)
      let bestDist2 = 0.55 * 0.55
      let bestDot = -1
      for (let dx = -1; dx <= 1; dx++) for (let dy = -1; dy <= 1; dy++) for (let dz = -1; dz <= 1; dz++) {
        const arr = grid.get(`${cx + dx},${cy + dy},${cz + dz}`)
        if (!arr) continue
        for (let j = 0; j < arr.length; j += 6) {
          const rx = bx - arr[j], ry = by - arr[j + 1], rz = bz - arr[j + 2]
          const d2 = rx * rx + ry * ry + rz * rz
          if (d2 < bestDist2) {
            bestDist2 = d2
            bestDot = rx * arr[j + 3] + ry * arr[j + 4] + rz * arr[j + 5]
          }
        }
      }
      if (bestDist2 < 0.55 * 0.55 && bestDot > 0.12) clipped++
    }
  }
  return clipped
}

let totalRestClips = 0
let totalPeakClips = 0
let maxBgError = 0
let worstCollapse = 0

for (const sex of ['Male', 'Female']) {
  const mDoc = await io.read(`../android/app/src/main/assets/rig/${sex}/Muscles.glb`)
  const sDoc = await io.read(`../android/app/src/main/assets/rig/${sex}/Skeleton.glb`)
  const mNodes = mDoc.getRoot().listNodes().filter(n => n.getMesh() && !n.getName().startsWith('prop:'))
  const sNodes = sDoc.getRoot().listNodes().filter(n => n.getMesh())

  const bgNodes = mNodes.filter(n => n.getName().startsWith('batch:Muscles:'))
  const bgMembers = bgNodes.reduce((s, n) => s + (n.getExtras().members?.length || 0), 0)
  const bgVerts = bgNodes.reduce((s, n) => s + n.getMesh().listPrimitives()[0].getAttribute('POSITION').getCount(), 0)
  const activeNodes = mNodes.filter(n => !n.getName().startsWith('batch:'))
  const activeVerts = activeNodes.reduce((s, n) => s + n.getMesh().listPrimitives()[0].getAttribute('POSITION').getCount(), 0)
  const ratioGap = (activeVerts / Math.max(1, activeNodes.length)) / (bgVerts / Math.max(1, bgMembers))
  maxBgError = Math.max(maxBgError, ratioGap)
  console.log(`[${sex}] active=${(activeVerts / activeNodes.length).toFixed(0)} v/part vs bg=${(bgVerts / bgMembers).toFixed(0)} v/part (gap=${ratioGap.toFixed(2)}x)`)

  const restM = sampleClipTransforms(mDoc, 'REST', 0)
  const restS = sampleClipTransforms(sDoc, 'REST', 0)
  const restBones = sNodes.map(n => evalMesh(n, restS))

  for (const figId of SAMPLE_FIGS) {
    const ex = exercises.find(e => e.fig === figId)
    const primeSet = new Set(ex.roles[sex].prime)
    const primeNodes = mNodes.filter(n => primeSet.has(n.getExtras().node))
    const restPrime = primeNodes.map(n => evalMesh(n, restM))
    const restC = measureOuterBoneClipping(restPrime, restBones)

    const peakM = sampleClipTransforms(mDoc, figId, 2.0)
    const peakS = sampleClipTransforms(sDoc, figId, 2.0)
    const peakPrime = primeNodes.map(n => evalMesh(n, peakM))
    const peakBones = sNodes.map(n => evalMesh(n, peakS))
    const peakC = measureOuterBoneClipping(peakPrime, peakBones)
    const collapse = Math.max(...peakPrime.map(p => p.maxCollapse), 0)
    worstCollapse = Math.max(worstCollapse, collapse)

    totalRestClips += restC
    totalPeakClips += peakC
    console.log(`  [${sex}] ${figId} ${ex.zh}: rest=${restC} -> peak=${peakC} (delta=${peakC - restC >= 0 ? '+' : ''}${peakC - restC}), maxLbsCollapse=${(collapse * 100).toFixed(1)}%`)
  }
}

const totalDelta = totalPeakClips - totalRestClips
console.log(`SUMMARY: rest=${totalRestClips}, peak=${totalPeakClips}, motionDelta=${totalDelta}, densityGap=${maxBgError.toFixed(2)}x, worstLbsCollapse=${(worstCollapse * 100).toFixed(1)}%`)

// TDD assertions:
// 1. Active-to-background muscle LOD density gap must be <= 2.1x (eliminates low-poly poke-through).
assert(maxBgError <= 2.1, `Active-vs-background LOD density gap too large (${maxBgError.toFixed(2)}x > 2.1x)`)
// 2. Peak outer bone clipping across all 14 representative clips must stay <= 600.
assert(totalPeakClips <= 600, `Peak outer bone clipping too high (${totalPeakClips} > 600)`)
// 3. Motion-induced bone clipping delta (PEAK - REST) across all 14 clips must stay <= +80.
assert(totalDelta <= 80, `Motion-induced bone clipping delta too high (+${totalDelta} > +80)`)
