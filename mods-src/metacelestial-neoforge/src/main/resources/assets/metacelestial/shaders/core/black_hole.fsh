#version 150

// The black hole in the arena's sky, worked out for every pixel.
//
// The quad this is drawn on is a picture of the hole seen from far away: its middle is the hole, and one unit across
// it is one hole radius (the event horizon's). For each pixel a ray of light is followed backward from the eye toward
// the hole. Near the hole it bends, the way light really does round a black hole (the pull below is the one that gives
// a light ray its true path round a hole that doesn't spin). The ray ends in one of three ways:
//   - it falls through the horizon: the pixel is black, and hides the sky behind it;
//   - it crosses the disk of matter turning round the hole: the pixel gets the disk's light there. A ray can cross the
//     disk, bend round the back of the hole and cross it again, which is why the far side of the disk shows as an arch
//     over the top of the hole and a thinner one under it;
//   - it gets away: nothing, except that a ray that only just got away, after skimming the hole, is the thin bright
//     ring at the edge of the dark.
//
// The disk is streaks of noise. Matter near the hole goes round faster than matter far out, so a streak is always
// being stretched; left alone it would wind up into mush. So the streaks are drawn twice, each copy wound for a while
// and then swapped for a fresh one while the other is at its clearest: the winding never stops and never piles up.

uniform float Time;     // ticks
uniform float Bright;   // 1 as a rule; the light dims and flares with the fight (what the hole hides stays hidden)
uniform float Size;     // 1 as a rule; smaller and the whole thing shrinks toward its middle
uniform float Mode;     // 0: light, and how much of the sky it hides, in one; 1: only the light; 2: only what it hides
uniform float Steps;    // how many steps a ray may take

in vec2 texCoord0;
out vec4 fragColor;

const float PI = 3.14159265;
const float EXTENT = 8.0;   // from the picture's middle to its edge, in hole radii
const float R_IN = 2.6;     // the disk, from here...
const float R_OUT = 7.2;    // ...to here
const float START = 14.0;   // where a ray starts, this far in front of the hole
const float TILT = 0.30;    // how far from edge-on the disk is seen
const float ROLL = 0.24;    // and how far the whole picture leans over

// the fight's colours
const vec3 BONE = vec3(0.984, 0.973, 0.937);
const vec3 GOLD = vec3(0.949, 0.831, 0.541);
const vec3 BLUSH = vec3(0.937, 0.475, 0.541);
const vec3 WOUND = vec3(0.820, 0.251, 0.506);
const vec3 ROT = vec3(0.494, 0.180, 0.518);

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

// smooth noise that repeats every `period` along x, so it can go round a circle without a seam
float ringNoise(vec2 p, float period) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float x0 = mod(i.x, period), x1 = mod(i.x + 1.0, period);
    float a = hash(vec2(x0, i.y)), b = hash(vec2(x1, i.y));
    float c = hash(vec2(x0, i.y + 1.0)), d = hash(vec2(x1, i.y + 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

// streaks: long round the disk, fine across it
float streaks(float r, float turn) {
    float u = turn / (2.0 * PI);
    float n = 0.0, amp = 0.5, fine = 1.0;
    for (int k = 0; k < 4; k++) {
        n += amp * ringNoise(vec2(u * 10.0 * fine, r * 2.6 * fine + float(k) * 7.3), 10.0 * fine);
        amp *= 0.5;
        fine *= 2.0;
    }
    return n;
}

// coldest to hottest
vec3 ramp(float t) {
    t = clamp(t, 0.0, 1.0);
    vec3 c = mix(ROT, WOUND, smoothstep(0.0, 0.28, t));
    c = mix(c, BLUSH, smoothstep(0.28, 0.5, t));
    c = mix(c, GOLD, smoothstep(0.5, 0.74, t));
    return mix(c, BONE, smoothstep(0.74, 1.0, t));
}

// the disk's light where a ray crosses it (rgb), and how solid it is there (a)
vec4 disk(vec3 x, vec3 going, vec3 axis, vec3 e1, vec3 e2) {
    float r = length(x);
    if (r < R_IN || r > R_OUT) {
        return vec4(0.0);
    }
    float turn = atan(dot(x, e2), dot(x, e1));
    float speed = 2.4 * pow(r, -1.5);
    float cycle = 300.0;
    float t1 = fract(Time / cycle), t2 = fract(Time / cycle + 0.5);
    float whole = Time * 0.0022;
    float n = streaks(r, turn - whole - (speed - 0.2) * t1 * cycle * 0.02) * (1.0 - abs(2.0 * t1 - 1.0))
            + streaks(r, turn - whole - (speed - 0.2) * t2 * cycle * 0.02 + 2.1) * (1.0 - abs(2.0 * t2 - 1.0));
    float edge = smoothstep(R_IN, R_IN + 0.5, r) * (1.0 - smoothstep(R_OUT - 2.8, R_OUT, r));
    float heat = pow(R_IN / r, 1.15);
    // the side turning toward the eye is brighter, the side turning away dimmer
    vec3 orbit = normalize(cross(axis, x));
    float beta = 0.8 * sqrt(0.5 / r);
    float toward = dot(orbit, -going);
    float doppler = sqrt(1.0 - beta * beta) / (1.0 - beta * toward);
    float glow = heat * edge * (0.5 + 1.6 * n * n) * pow(doppler, 2.4);
    // (the brightness levels off, so the hot side keeps its streaks instead of going flat white)
    vec3 colour = ramp(glow * 0.64 + 0.1 * (doppler - 1.0)) * (1.0 - exp(-glow * 1.6)) * 1.3;
    return vec4(colour, clamp(glow * 1.5, 0.0, 1.0) * edge);
}

void main() {
    vec2 uv = vec2(texCoord0.x * 2.0 - 1.0, 1.0 - texCoord0.y * 2.0);
    vec2 p = uv * EXTENT / max(Size, 0.02);
    float cr = cos(ROLL), sr = sin(ROLL);
    p = vec2(p.x * cr + p.y * sr, -p.x * sr + p.y * cr);
    float b = length(p);

    vec3 light = vec3(0.0);
    float hidden = 0.0;

    // only rays that pass near the hole or the disk are worth following
    if (b < 5.6 || (abs(p.x) < R_OUT + 1.0 && abs(p.y) < 4.2)) {
        vec3 x = vec3(p, -START);
        vec3 v = vec3(0.0, 0.0, 1.0);
        vec3 axis = normalize(vec3(0.0, cos(TILT), -sin(TILT)));
        vec3 e1 = vec3(1.0, 0.0, 0.0);
        vec3 e2 = cross(axis, e1);
        vec3 spin = cross(x, v);
        float h2 = dot(spin, spin);
        float side = dot(x, axis);
        float closest = 1000.0;
        bool gone = false;
        float r = length(x);
        for (int i = 0; i < 160; i++) {
            if (float(i) >= Steps) {
                break;
            }
            float r2 = dot(x, x);
            r = sqrt(r2);
            closest = min(closest, r);
            if (r < 1.0) {
                hidden = 1.0;
                gone = true;
                break;
            }
            float dt = clamp(0.16 * (r - 0.6), 0.04, 1.2);
            v += -1.5 * h2 * x / (r2 * r2 * r) * dt;
            vec3 next = x + v * dt;
            float nextSide = dot(next, axis);
            if (nextSide * side < 0.0) {
                vec3 hit = mix(x, next, side / (side - nextSide));
                vec4 d = disk(hit, normalize(v), axis, e1, e2);
                light += (1.0 - hidden) * d.rgb;
                hidden += (1.0 - hidden) * d.a;
                if (hidden > 0.995) {
                    gone = true;
                    break;
                }
            }
            side = nextSide;
            x = next;
            if (r > START + 2.0 && dot(x, v) > 0.0) {
                gone = true;
                break;
            }
        }
        if (!gone && r < 2.2) {
            hidden = 1.0; // still circling the hole when its steps ran out: it wasn't coming back
        }
        // the last light that gets away
        float ring = exp(-max(0.0, closest - 1.5) * 7.0) * step(1.0, closest);
        light += (1.0 - hidden) * mix(GOLD, BONE, 0.7) * ring * 1.3;
    }

    // a haze round all of it, gone before the picture's edge
    float fade = 1.0 - smoothstep(0.7, 1.0, max(abs(uv.x), abs(uv.y)));
    light += (1.0 - hidden) * mix(ROT, WOUND, 0.35) * 0.34 * exp(-b * 0.3) * fade;
    light *= Bright;

    if (Mode < 0.5) {
        fragColor = vec4(light, hidden);
    } else if (Mode < 1.5) {
        fragColor = vec4(light, 1.0);
    } else {
        fragColor = vec4(0.016, 0.012, 0.008, hidden);
    }
}
