package com.example.engine

import android.opengl.GLES20
import android.util.Log

/**
 * GLSL shader suite implementing:
 * - HDRI Atmospheric Sky Dome (Rayleigh/Mie scattering + drifting clouds + sun disk)
 * - Displacement-mapped road & terrain with Roughness map, Ambient Occlusion, Planar Reflection & Volumetric Fog
 * - Dual-lobe Clear-Coat PBR superbike shader with part-based roughness & vertex AO
 * - Soft radial glowing Particle System (nitro flames, sparks, smoke, rain, snow, embers)
 * - Offscreen FBO Post-Process pass: Depth of Field (DOF) bokeh + ACES Filmic Color Grading + chromatic speed aberration
 */
object ShaderLibrary {
    private const val TAG = "ShaderLibrary"

    fun linkProgram(vertSrc: String, fragSrc: String, name: String): Int {
        val v = compileShader(GLES20.GL_VERTEX_SHADER, vertSrc, "$name.vert")
        val f = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc, "$name.frag")
        if (v == 0 || f == 0) return 0
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, v)
        GLES20.glAttachShader(prog, f)
        GLES20.glLinkProgram(prog)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(v)
        GLES20.glDeleteShader(f)
        if (status[0] == 0) {
            Log.e(TAG, "Program link failed ($name): ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String, label: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Shader compile failed ($label): ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    // ========================================================================
    // 1. HDRI ATMOSPHERIC SKY DOME SHADER
    // ========================================================================
    const val SKY_VERT = """
        uniform mat4 uViewProj;
        attribute vec3 aPos;
        varying vec3 vDir;
        void main() {
            vDir = normalize(aPos);
            vec4 pos = uViewProj * vec4(aPos, 1.0);
            gl_Position = vec4(pos.xy, pos.w * 0.9999, pos.w);
        }
    """

    const val SKY_FRAG = """
        precision mediump float;
        varying vec3 vDir;
        uniform vec3 uSkyZenith;
        uniform vec3 uSkyHorizon;
        uniform vec3 uSunColor;
        uniform vec3 uSunDir;
        uniform float uTime;
        uniform float uLightning;

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        float noise2(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            f = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + vec2(1.0, 0.0));
            float c = hash21(i + vec2(0.0, 1.0));
            float d = hash21(i + vec2(1.0, 1.0));
            return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
        }

        float fbm(vec2 p) {
            float v = 0.0;
            float a = 0.5;
            for (int i = 0; i < 4; i++) {
                v += a * noise2(p);
                p *= 2.04;
                a *= 0.5;
            }
            return v;
        }

        void main() {
            vec3 d = normalize(vDir);
            float h = clamp(d.y * 1.15 + 0.08, 0.0, 1.0);
            vec3 sky = mix(uSkyHorizon, uSkyZenith, pow(h, 0.58));

            // Mie forward scattering sun halo + crisp sun disk
            float sunDot = max(dot(d, normalize(uSunDir)), 0.0);
            sky += uSunColor * pow(sunDot, 12.0) * 0.55;
            sky += uSunColor * pow(sunDot, 220.0) * 2.4;

            // Layered drifting HDRI clouds
            if (d.y > 0.01) {
                vec2 cloudUv = d.xz / (d.y + 0.22) * 1.45 + vec2(uTime * 0.014, uTime * 0.008);
                float c = fbm(cloudUv);
                float cloudMask = smoothstep(0.46, 0.80, c) * smoothstep(0.01, 0.26, d.y);
                vec3 cloudBase = mix(uSkyHorizon * 0.88, vec3(1.0), 0.35);
                vec3 cloudLit = cloudBase + uSunColor * pow(sunDot, 4.0) * 0.65;
                sky = mix(sky, cloudLit, cloudMask * 0.62);
            } else {
                sky = mix(uSkyHorizon * 0.55, uSkyZenith * 0.25, clamp(-d.y * 3.0, 0.0, 1.0));
            }

            // Lightning flash on storm maps
            sky += vec3(0.75, 0.85, 1.0) * uLightning * 0.85;

            gl_FragColor = vec4(sky, 1.0);
        }
    """

    // ========================================================================
    // 2. ROAD & TERRAIN PBR SHADER
    // (Displacement Map + Roughness Map + Ambient Occlusion + Planar Reflection + Volumetric Fog)
    // ========================================================================
    const val ROAD_VERT = """
        uniform mat4 uViewProj;
        uniform float uDispScale;
        attribute vec3 aPos;
        attribute vec3 aNormal;
        attribute vec2 aUv;
        attribute float aSurfaceType; // 0=road, 1=curb, 2=terrain, 3=guardrail, 4=gantry
        attribute float aAo;
        varying vec3 vWorldPos;
        varying vec3 vNormal;
        varying vec2 vUv;
        varying float vType;
        varying float vAo;

        void main() {
            vec3 p = aPos;
            // Procedural vertex displacement map for terrain ridges & asphalt micro-undulation
            if (aSurfaceType > 1.5 && aSurfaceType < 2.5) {
                float disp = sin(p.x * 0.14 + p.z * 0.05) * cos(p.z * 0.075 - p.x * 0.06) * 1.15;
                disp += sin(p.x * 0.37 - p.z * 0.19) * 0.38;
                p.y += disp * uDispScale;
            } else if (aSurfaceType < 0.5) {
                float micro = sin(p.z * 0.42 + p.x * 0.65) * 0.018;
                p.y += micro * uDispScale;
            }
            vWorldPos = p;
            vNormal = normalize(aNormal);
            vUv = aUv;
            vType = aSurfaceType;
            vAo = aAo;
            gl_Position = uViewProj * vec4(p, 1.0);
        }
    """

    const val ROAD_FRAG = """
        precision mediump float;
        varying vec3 vWorldPos;
        varying vec3 vNormal;
        varying vec2 vUv;
        varying float vType;
        varying float vAo;

        uniform vec3 uCamPos;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform vec3 uSkyZenith;
        uniform vec3 uSkyHorizon;
        uniform vec3 uFogColor;
        uniform float uFogDensity;
        uniform vec3 uRoadTint;
        uniform vec3 uCurbA;
        uniform vec3 uCurbB;
        uniform vec3 uTerrainA;
        uniform vec3 uTerrainB;
        uniform float uWetness;
        uniform float uRoughnessBase;
        uniform float uTime;
        uniform vec3 uBikePos[6]; // x=latOffset, y=worldY, z=worldZ for contact AO + planar reflection!
        uniform vec3 uBikeCol[6];
        uniform int uBikeCount;
        uniform float uTrackEndZ;

        float hash21(vec2 p) {
            p = fract(p * vec2(234.34, 435.345));
            p += dot(p, p + 34.23);
            return fract(p.x * p.y);
        }

        float noise2(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            f = f * f * (3.0 - 2.0 * f);
            return mix(
                mix(hash21(i), hash21(i + vec2(1.0, 0.0)), f.x),
                mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), f.x),
                f.y
            );
        }

        void main() {
            vec3 N = normalize(vNormal);
            vec3 V = normalize(uCamPos - vWorldPos);
            vec3 L = normalize(uSunDir);
            vec3 baseColor = uRoadTint;
            float roughness = uRoughnessBase;
            float ao = vAo;
            vec3 emissive = vec3(0.0);

            if (vType < 0.5) {
                // ASPHALT ROAD with procedural Roughness Map + Displacement Normal Perturbation
                float grain = noise2(vec2(vUv.x * 26.0, vUv.y * 0.45));
                float fine = noise2(vec2(vUv.x * 78.0, vUv.y * 1.4));
                float puddle = smoothstep(0.46, 0.72, noise2(vec2(vUv.x * 3.8, vUv.y * 0.045))) * uWetness;

                // Bump normal perturbation from procedural displacement
                float bumpX = (grain - 0.5) * 0.14 + (fine - 0.5) * 0.06;
                float bumpZ = (fine - 0.5) * 0.10;
                N = normalize(N + vec3(bumpX * (1.0 - puddle * 0.8), 0.0, bumpZ * (1.0 - puddle * 0.8)));

                baseColor = uRoadTint * (0.86 + grain * 0.24 + fine * 0.10);
                // Darken asphalt inside wet puddles
                baseColor *= mix(1.0, 0.54, puddle);
                roughness = mix(uRoughnessBase * (0.78 + fine * 0.36), 0.055, puddle);

                // Painted racing lane markings & edge lines
                float edge = abs(vUv.x - 0.5);
                if (edge > 0.455 && edge < 0.485) {
                    baseColor = mix(baseColor, vec3(0.92, 0.94, 0.98), 0.90);
                    roughness = 0.32;
                }
                // Dashed center lines (2 lanes)
                float dash = step(0.42, fract(vUv.y * 0.085));
                if ((abs(vUv.x - 0.33) < 0.011 || abs(vUv.x - 0.67) < 0.011) && dash > 0.5) {
                    baseColor = mix(baseColor, vec3(0.94, 0.86, 0.65), 0.82);
                    roughness = 0.35;
                }

                // Start/Finish checkered line
                float nearStart = step(abs(vUv.y - 2.0), 2.5);
                float nearFinish = step(abs(vUv.y - uTrackEndZ), 3.0);
                if (nearStart + nearFinish > 0.5) {
                    float checker = mod(floor(vUv.x * 16.0) + floor(vUv.y * 0.9), 2.0);
                    baseColor = mix(vec3(0.08), vec3(0.96), checker);
                    emissive += vec3(1.0, 0.42, 0.12) * nearFinish * 0.35;
                    roughness = 0.28;
                }

                // Contact Ambient Occlusion & Planar Bike Reflections under racers!
                vec3 planarBikeRefl = vec3(0.0);
                for (int i = 0; i < 6; i++) {
                    if (i >= uBikeCount) break;
                    vec2 d = vWorldPos.xz - uBikePos[i].xz;
                    // Tight contact shadow AO ellipse directly under the bike
                    float aoDist = (d.x * d.x) / 0.62 + (d.y * d.y) / 2.9;
                    ao *= mix(0.24, 1.0, smoothstep(0.0, 1.25, aoDist));
                    // Planar reflection silhouette & taillight streak trailing toward camera
                    vec2 rd = vec2(d.x, (d.y + 1.8) * 0.42);
                    float rDist = rd.x * rd.x / 0.58 + rd.y * rd.y / 3.4;
                    float mask = (1.0 - smoothstep(0.0, 1.2, rDist)) * (0.35 + uWetness * 0.65);
                    planarBikeRefl += uBikeCol[i] * mask * 0.45;
                }
                // Wet planar HDRI sky reflection + Fresnel
                float NdotV = max(dot(N, V), 0.0);
                float fresnel = pow(1.0 - NdotV, 3.6);
                vec3 R = reflect(-V, N);
                float rh = clamp(R.y * 1.4 + 0.12, 0.0, 1.0);
                vec3 skyRefl = mix(uSkyHorizon, uSkyZenith, rh);
                // Overhead light streaks reflected on wet road
                float lightStrip = pow(max(0.0, sin(vUv.y * 0.14)), 14.0) * (0.2 + uWetness * 0.8);
                skyRefl += uSunColor * lightStrip * 0.45;

                float reflStrength = mix(0.08, 0.62, max(uWetness * 0.7, puddle)) * (0.30 + fresnel * 0.70);
                baseColor = mix(baseColor, skyRefl, reflStrength) + planarBikeRefl;

            } else if (vType < 1.5) {
                // 3D RACING CURBS (alternating biome stripe + AO seam)
                float stripe = step(0.5, fract(vUv.y * 0.28));
                baseColor = mix(uCurbA, uCurbB, stripe);
                roughness = 0.46 - uWetness * 0.22;
                ao *= 0.90;
            } else if (vType < 2.5) {
                // DISPLACED SIDE TERRAIN with slope/height blending
                float macro = noise2(vec2(vWorldPos.x * 0.065, vWorldPos.z * 0.055));
                baseColor = mix(uTerrainA, uTerrainB, clamp(macro * 0.85 + vWorldPos.y * 0.04, 0.0, 1.0));
                roughness = 0.88;
            } else if (vType < 3.5) {
                // METALLIC GUARDRAIL with pulsing corner guide lights
                baseColor = vec3(0.56, 0.60, 0.68);
                float guide = step(0.92, fract(vUv.y * 0.08 + 0.1));
                emissive += mix(uCurbA, uSunColor, 0.4) * guide * 1.4;
                roughness = 0.24;
            } else {
                // GANTRY / PILLAR / BIOME PROP
                float winBand = step(0.45, fract(vUv.y * 2.2)) * step(0.35, fract(vUv.x * 3.0));
                baseColor = mix(uTerrainA * 0.8, uCurbA * 0.65, step(0.65, vUv.y));
                emissive += uSunColor * winBand * 0.45 * step(0.15, vUv.y);
                roughness = 0.42;
            }

            // Blinn-Phong / GGX-approximated direct sunlight + clear wet specularity
            float NdotL = max(dot(N, L), 0.0);
            vec3 H = normalize(L + V);
            float specPow = mix(160.0, 8.0, roughness * roughness);
            float spec = pow(max(dot(N, H), 0.0), specPow) * mix(1.35, 0.10, roughness);

            vec3 ambient = mix(uSkyHorizon * 0.34, uSkyZenith * 0.46, 0.5) * ao;
            vec3 lit = baseColor * (ambient + uSunColor * NdotL * 0.92) * ao + uSunColor * spec * 0.85 + emissive;

            // Volumetric height + exponential distance fog with sun forward-scatter!
            float dist = length(uCamPos - vWorldPos);
            float heightAtten = exp(-max(vWorldPos.y, 0.0) * 0.065);
            float fogAmount = 1.0 - exp(-pow(dist * uFogDensity * (0.72 + 0.45 * heightAtten), 1.35));
            fogAmount = clamp(fogAmount, 0.0, 1.0);
            float sunScatter = pow(max(dot(-V, L), 0.0), 6.0);
            vec3 volFogCol = uFogColor + uSunColor * sunScatter * 0.52;

            vec3 finalCol = mix(lit, volFogCol, fogAmount);
            gl_FragColor = vec4(finalCol, 1.0);
        }
    """

    // ========================================================================
    // 3. DUAL-LOBE CLEAR-COAT PBR SUPERBIKE SHADER
    // (Metallic Flake Base + Fresnel Clear Coat + Part Roughness + Baked AO)
    // ========================================================================
    const val BIKE_VERT = """
        uniform mat4 uMvp;
        uniform mat4 uModel;
        attribute vec3 aPos;
        attribute vec3 aNormal;
        attribute float aMatId; // 0=rubber/tire, 1=clearcoat fairing, 2=accent stripe, 3=metal/alloy, 4=emissive, 5=rider/dark
        attribute float aAo;
        varying vec3 vWorldPos;
        varying vec3 vNormal;
        varying float vMatId;
        varying float vAo;

        void main() {
            vec4 wp = uModel * vec4(aPos, 1.0);
            vWorldPos = wp.xyz;
            vNormal = normalize(mat3(uModel) * aNormal);
            vMatId = aMatId;
            vAo = aAo;
            gl_Position = uMvp * vec4(aPos, 1.0);
        }
    """

    const val BIKE_FRAG = """
        precision mediump float;
        varying vec3 vWorldPos;
        varying vec3 vNormal;
        varying float vMatId;
        varying float vAo;

        uniform vec3 uCamPos;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform vec3 uSkyZenith;
        uniform vec3 uSkyHorizon;
        uniform vec3 uFogColor;
        uniform float uFogDensity;
        uniform vec3 uPaintColor;
        uniform vec3 uAccentColor;
        uniform float uClearCoat;
        uniform float uBrakeGlow;
        uniform float uNitroGlow;

        void main() {
            vec3 N = normalize(vNormal);
            vec3 V = normalize(uCamPos - vWorldPos);
            vec3 L = normalize(uSunDir);
            vec3 R = reflect(-V, N);
            float NdotL = max(dot(N, L), 0.0);
            float NdotV = max(dot(N, V), 0.0);
            float fresnel = pow(1.0 - NdotV, 4.0);

            vec3 albedo = uPaintColor;
            float metallic = 0.0;
            float roughness = 0.4;
            float coatStrength = 0.0;
            vec3 emissive = vec3(0.0);

            if (vMatId < 0.5) {
                // Tire Rubber (high roughness, matte dark charcoal)
                albedo = vec3(0.07, 0.075, 0.085);
                roughness = 0.86;
            } else if (vMatId < 1.5) {
                // Primary Fairing & Tank (metallic flake + dual-lobe Clear Coat!)
                albedo = uPaintColor;
                metallic = 0.55;
                roughness = 0.24;
                coatStrength = uClearCoat;
            } else if (vMatId < 2.5) {
                // Racing Livery Accent Stripe (high gloss clear coat)
                albedo = uAccentColor;
                metallic = 0.40;
                roughness = 0.16;
                coatStrength = uClearCoat * 1.15;
            } else if (vMatId < 3.5) {
                // Brushed Aluminum / Titanium Exhaust / Brake Discs
                albedo = vec3(0.68, 0.72, 0.78);
                metallic = 0.90;
                roughness = 0.22;
                coatStrength = 0.35;
            } else if (vMatId < 4.5) {
                // LED Headlight / Tail Brake Light / Nitro Ring
                albedo = vec3(0.95, 0.98, 1.0);
                emissive = mix(vec3(1.0, 0.12, 0.08) * (1.2 + uBrakeGlow * 2.2), vec3(0.15, 0.88, 1.0) * (1.0 + uNitroGlow * 2.6), step(0.1, vNormal.z * -1.0));
                roughness = 0.08;
            } else {
                // Rider racing leather & dark windscreen visor
                albedo = vec3(0.10, 0.12, 0.16);
                metallic = 0.18;
                roughness = 0.42;
                coatStrength = 0.65;
            }

            // HDRI environment sky reflection
            float rh = clamp(R.y * 1.3 + 0.18, 0.0, 1.0);
            vec3 envRefl = mix(uSkyHorizon, uSkyZenith, rh);
            envRefl += uSunColor * pow(max(dot(R, L), 0.0), 18.0) * 0.7;

            // Base lobe diffuse + metallic specular
            vec3 H = normalize(L + V);
            float basePow = mix(120.0, 8.0, roughness * roughness);
            float baseSpec = pow(max(dot(N, H), 0.0), basePow) * mix(1.4, 0.15, roughness);

            // Secondary CLEAR COAT lobe (ultra-sharp specular + crisp Fresnel sky reflection!)
            float coatSpec = pow(max(dot(N, H), 0.0), 210.0) * coatStrength * 1.85;
            vec3 coatRefl = envRefl * (0.20 + fresnel * 0.85) * coatStrength * 0.78;

            vec3 ambient = envRefl * 0.44 * vAo;
            vec3 diffuse = albedo * (1.0 - metallic * 0.55) * (ambient + uSunColor * NdotL * 1.05);
            vec3 specCol = mix(vec3(1.0), albedo, metallic) * baseSpec * uSunColor;
            vec3 rim = uAccentColor * pow(1.0 - NdotV, 3.0) * 0.28 * coatStrength;

            vec3 color = (diffuse + specCol + coatRefl + vec3(coatSpec) * uSunColor + rim) * vAo + emissive;

            // Subtle volumetric fog integration
            float dist = length(uCamPos - vWorldPos);
            float fogAmount = clamp(1.0 - exp(-dist * uFogDensity * 0.75), 0.0, 0.92);
            color = mix(color, uFogColor, fogAmount);

            gl_FragColor = vec4(color, 1.0);
        }
    """

    // ========================================================================
    // 4. GPU PARTICLE SYSTEM SHADER (Flames, Sparks, Tire Smoke, Rain, Snow, Embers)
    // ========================================================================
    const val PARTICLE_VERT = """
        uniform mat4 uViewProj;
        uniform float uPointScale;
        attribute vec3 aPos;
        attribute vec4 aColor;
        attribute float aSize;
        varying vec4 vColor;
        void main() {
            vColor = aColor;
            vec4 clip = uViewProj * vec4(aPos, 1.0);
            gl_Position = clip;
            gl_PointSize = clamp((aSize * uPointScale) / max(clip.w, 0.8), 2.0, 72.0);
        }
    """

    const val PARTICLE_FRAG = """
        precision mediump float;
        varying vec4 vColor;
        void main() {
            vec2 c = gl_PointCoord - vec2(0.5);
            float d = length(c) * 2.0;
            if (d > 1.0) discard;
            float soft = pow(1.0 - d, 1.65);
            gl_FragColor = vec4(vColor.rgb, vColor.a * soft);
        }
    """

    // ========================================================================
    // 5. FULLSCREEN POST-PROCESS: DEPTH OF FIELD + ACES COLOR GRADING + SPEED ABERRATION
    // ========================================================================
    const val POST_VERT = """
        attribute vec2 aPos;
        varying vec2 vUv;
        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """

    const val POST_FRAG = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uSceneTex;
        uniform vec2 uTexelSize;
        uniform float uDofAmount;       // 0..1 depth-of-field bokeh intensity
        uniform float uAberration;      // chromatic aberration on nitro
        uniform vec3 uGradeTint;
        uniform float uContrast;
        uniform float uSaturation;
        uniform float uFlash;           // impact red/orange flash

        vec3 acesFilm(vec3 x) {
            return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
        }

        void main() {
            vec2 centered = vUv - vec2(0.5);
            float distEdge = length(centered * vec2(1.0, 0.85));

            // Chromatic speed aberration at screen periphery during Nitro
            vec2 shift = centered * uAberration * distEdge;
            vec3 col;
            col.r = texture2D(uSceneTex, vUv + shift).r;
            col.g = texture2D(uSceneTex, vUv).g;
            col.b = texture2D(uSceneTex, vUv - shift).b;

            // Depth of Field (DOF) bokeh blur weighted toward edges & distant upper horizon
            float dofMask = smoothstep(0.28, 0.78, distEdge) * uDofAmount;
            if (dofMask > 0.02) {
                vec2 r = uTexelSize * (2.6 * dofMask);
                vec3 blur = col * 0.28;
                blur += texture2D(uSceneTex, vUv + vec2( r.x,  0.0)).rgb * 0.12;
                blur += texture2D(uSceneTex, vUv + vec2(-r.x,  0.0)).rgb * 0.12;
                blur += texture2D(uSceneTex, vUv + vec2( 0.0,  r.y)).rgb * 0.12;
                blur += texture2D(uSceneTex, vUv + vec2( 0.0, -r.y)).rgb * 0.12;
                blur += texture2D(uSceneTex, vUv + vec2( r.x,  r.y) * 0.75).rgb * 0.06;
                blur += texture2D(uSceneTex, vUv + vec2(-r.x,  r.y) * 0.75).rgb * 0.06;
                blur += texture2D(uSceneTex, vUv + vec2( r.x, -r.y) * 0.75).rgb * 0.06;
                blur += texture2D(uSceneTex, vUv + vec2(-r.x, -r.y) * 0.75).rgb * 0.06;
                col = mix(col, blur, clamp(dofMask * 1.15, 0.0, 0.85));
            }

            // Color Grading: Tint + Saturation + Contrast + ACES Filmic Tone Map
            col *= uGradeTint;
            float luma = dot(col, vec3(0.2126, 0.7152, 0.0722));
            col = mix(vec3(luma), col, uSaturation);
            col = (col - 0.5) * uContrast + 0.5;
            col = acesFilm(max(col, vec3(0.0)));

            // Cinematic Vignette + Impact Flash
            float vig = 1.0 - smoothstep(0.45, 0.98, distEdge) * 0.38;
            col *= vig;
            col = mix(col, vec3(1.0, 0.25, 0.08), uFlash * 0.35);

            gl_FragColor = vec4(col, 1.0);
        }
    """
}
