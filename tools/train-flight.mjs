// Sample from a 200 ms grid with variable decoding delay. Positions are
// quantized to the analysis raster. No participant video is used.
import { exportModel, randomSource, train } from './train-network.mjs'

const random = randomSource(73981)
const range = values => Math.max(...values) - Math.min(...values)
const sample = fn => Array.from({length: 5}, (_, i) => fn(i))
function acceleration(t, v) {
    return [1, 2, 3].map(i => {
        const before = (v[i]-v[i-1]) / (t[i]-t[i-1])
        const after = (v[i+1]-v[i]) / (t[i+1]-t[i])
        return 2*(after-before)/(t[i+1]-t[i-1])
    })
}

function example() {
    const delay = random(.015,.36)
    const t = sample(i => i + random(0,delay))
    const u = t.map(time => (time-t[2])*.5)
    const amplitude = random(.036,.235)
    const offset = random(-.22,.22)
    const speed = random(.032,.285) * (random() < .5 ? 1 : -1)
    const drift = random(-.009,.009)
    const x = u.map(v => .5 + speed*v + drift*v*v)
    const y = u.map(v => .28 + amplitude*(v-offset)**2)
    const width = random(115,256), height = random(107,256)
    const noise = random(.001,.006)
    const size = random(4.5,23)
    const fill = random(.54,.91)
    const blur = random(0,.18)
    const diameter = u.map(v => size*(1 + .06*v + blur*Math.abs(v) + random(-.07,.07)))
    const density = u.map(v => fill - blur*Math.abs(v)*.4 + random(-.082,.082))
    const kind = Math.floor(random(0,16))
    const index = Math.floor(random(0,5))
    const jump = random(.034,.19) * (random() < .5 ? -1 : 1)
    switch (kind) {
        case 6: u.forEach((v,i) => x[i] = .5 + speed*Math.abs(v)); break
        case 7: u.forEach((v,i) => y[i] = .3 + amplitude*Math.abs(v-offset)); break
        case 8: u.forEach((v,i) => y[i] = .5 + jump*v); break
        case 9: x.fill(.5); y.fill(.4); break
        case 10: x[index] += jump; break
        case 11: y[index] += jump; break
        case 12: diameter[index] *= random(1.4,1.94); break
        case 13: density[index] += random(.25,.43)*(fill > .75 ? -1 : 1); break
        case 14: x[3] += jump; x[4] += jump; break
        case 15: u.forEach((v,i) => y[i] = .32 + amplitude*v**4); break
    }
    for (let i = 0; i < 5; i++) {
        x[i] = Math.round((x[i]+random(-noise,noise))*width*2)/(width*2)
        y[i] = Math.round((y[i]+random(-noise,noise))*height*2)/(height*2)
        diameter[i] = Math.round(diameter[i]*2)/2
    }
    const left = (y[0]-y[2]) / u[0]**2
    const right = (y[4]-y[2]) / u[4]**2
    const ax = acceleration(t,x), ay = acceleration(t,y)
    const change = [1,2,3,4].map(i => Math.abs(Math.log(diameter[i]/diameter[i-1])))
    return [[
        Math.min(left,right)*10, Math.abs(left-right)*8, Math.abs(x[4]-x[0])*12/(t[4]-t[0]),
        Math.max(...ax.map(Math.abs))*20, range(ay)*15,
        (ay[0]+ay[1]+ay[2])*5, (Math.max(...diameter)/Math.min(...diameter)-1)*3,
        range(density)*4, Math.min(...ay)*10, Math.max(...change)*4,
    ], Number(kind < 6)]
}

const weights = train({ random, example, inputs: 10, hidden: 16, classes: 2, epochs: 10, samples: 22000 })
exportModel(new URL('../core/src/main/kotlin/dev/helto/core/FlightWeights.kt', import.meta.url),
    'dev.helto.core', 'FlightWeights', 'tools/train-flight.mjs', weights)
