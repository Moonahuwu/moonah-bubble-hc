#version 150

// Bends the light of the finished frame, one lens at a time.
//
// This runs once the world is drawn (and after a shader pack has finished with it). Every pixel is a ray of light from
// the eye. A lens is a cone round a direction from the eye, and it turns the rays that pass through it: toward the
// cone's middle or away from it, round it, or in ripples. The pixel then shows what the frame had where the turned ray
// points. Nothing new is drawn: the frame's own pixels are moved and stretched.
//
// Each lens is a pass of its own over the whole frame, the farthest lens first, so a near lens bends what the far ones
// have already bent (Bend.java runs the passes).
//
// A lens only bends what lies behind it. The frame's depth says how far away each pixel is, and anything nearer than
// the lens is left alone. The sky counts as farther than anything, so a lens can be set to bend the sky alone.
//
// A turned ray can point at something the frame can't show: a place off the screen's edge, or something in front of
// the lens (the player standing before it must not be smeared round it). Then the ray is turned less, by so much that
// it stops short of that place; see `reach` in main.
//
// The lens is one mat4:
//   [0] = (the direction to its middle, x y z; the angle of what sits in its middle and is left alone)
//   [1] = (the angle where the bending ends; bent from this distance on; over this many blocks it comes in; pull)
//   [2] = (twist; ripple size; number of ripples; where the ripples are in their run, 0 to 1)
//   [3] = (over this part of its width, from the inner edge, the pull and the twist come in; 0: all of it at once)
// Angles are in radians from the lens's middle.

uniform sampler2D Sampler0;   // the frame
uniform sampler2D Sampler1;   // and how deep each of its pixels is
uniform mat4 ToScreen;        // from a place seen from the eye (in the world's own directions) to the screen
uniform mat4 FromScreen;      // and back
uniform mat4 Lens;
uniform float Fringe;         // how far red and blue part where the bending is strong

in vec2 texCoord0;
out vec4 fragColor;

// which way the eye looks through this pixel
vec3 rayAt(vec2 uv) {
    vec4 far = FromScreen * vec4(uv * 2.0 - 1.0, 1.0, 1.0);
    vec4 near = FromScreen * vec4(uv * 2.0 - 1.0, -1.0, 1.0);
    return normalize(far.xyz / far.w - near.xyz / near.w);
}

// how far from the eye what this pixel shows is. The sky is where nothing was drawn, and is farther than anything
float farAt(vec2 uv) {
    float depth = texture(Sampler1, uv).r;
    if (depth >= 1.0) {
        return 1.0e9;
    }
    vec4 p = FromScreen * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return length(p.xyz / p.w);
}

// where on the screen a ray lands
vec2 screenOf(vec3 ray) {
    vec4 c = ToScreen * vec4(ray * 64.0, 1.0);
    return c.xy / max(c.w, 0.0001) * 0.5 + 0.5;
}

// can the frame show a ray bent to this place on the screen? Not off its edge, and not what is in front of the lens
bool shows(vec2 at, float behind) {
    return at == clamp(at, 0.0, 1.0) && farAt(at) >= behind;
}

void main() {
    vec2 uv = texCoord0;
    fragColor = texture(Sampler0, uv);

    vec3 axis = Lens[0].xyz;
    float inner = Lens[0].w;
    float outer = Lens[1].x;
    float behind = Lens[1].y;
    vec3 ray = rayAt(uv);
    float along = dot(ray, axis);
    float angle = acos(clamp(along, -1.0, 1.0));
    if (angle >= outer || angle <= inner) {
        return;
    }
    float much = smoothstep(behind, behind + Lens[1].z, farAt(uv));
    vec3 across = ray - axis * along;
    float len = length(across);
    if (much <= 0.0 || len < 0.00001) {
        return;
    }
    across /= len;

    // the turned ray: at another angle from the lens's middle, and turned round it
    float u = (angle - inner) / (outer - inner);
    float w = (1.0 - u) * (1.0 - u) * (1.0 - u);          // all of it at the inner edge, none at the outer
    // (unless it is to come in gently: then what crosses the inner edge runs on without a kink, and is bent farther out)
    if (Lens[3].x > 0.0) {
        w *= smoothstep(0.0, Lens[3].x, u);
    }
    float bent = inner + (angle - inner) * (1.0 + Lens[1].w * w * much)
            + Lens[2].y * much * (outer - inner) * 4.0 * u * (1.0 - u) * sin(6.2831853 * (u * Lens[2].z - Lens[2].w));
    bent = clamp(bent, 0.0, 3.1);
    float turn = Lens[2].x * w * much;
    across = across * cos(turn) + cross(axis, across) * sin(turn);
    vec3 to = axis * cos(bent) + across * sin(bent);
    vec2 shift = screenOf(to) - screenOf(ray);

    // `reach`: how many shifts away the first place is that the frame can't show, looking up to two shifts ahead (first
    // in four strides, then by halving between the last place it can show and the first it can't).
    float reach = 2.0;
    for (int i = 1; i <= 4; i++) {
        if (!shows(uv + shift * (0.5 * float(i)), behind)) {
            float can = 0.5 * float(i - 1);
            float cannot = 0.5 * float(i);
            for (int j = 0; j < 4; j++) {
                float mid = 0.5 * (can + cannot);
                if (shows(uv + shift * mid, behind)) {
                    can = mid;
                } else {
                    cannot = mid;
                }
            }
            reach = can;
            break;
        }
    }
    // With that place two shifts away or more the whole shift is taken; nearer, less and less of it, and always short
    // of the place itself. So the picture is squeezed against an edge it can't cross and not smeared along it.
    shift *= reach - 0.25 * reach * reach;

    // where light is bent hard its colours part a little: red least, blue most
    float red = texture(Sampler0, uv + shift * (1.0 - Fringe)).r;
    float blue = texture(Sampler0, clamp(uv + shift * (1.0 + Fringe), 0.0, 1.0)).b;
    fragColor = vec4(red, texture(Sampler0, uv + shift).g, blue, fragColor.a);
}
