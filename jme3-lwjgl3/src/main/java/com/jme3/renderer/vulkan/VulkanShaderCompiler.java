/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
 * LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.renderer.vulkan;

import com.jme3.renderer.RendererException;
import com.jme3.shader.Shader.ShaderSource;
import com.jme3.shader.Shader.ShaderType;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.lwjgl.Version;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.util.shaderc.Shaderc.*;
import static org.lwjgl.vulkan.VK13.VK_API_VERSION_1_3;

/**
 * Compiles the engine's OpenGL-style GLSL to SPIR-V. Uniforms outside of blocks
 * are collected in a uniform block by the compiler.
 */
final class VulkanShaderCompiler {

    private static final int MIN_VERSION = 150;
    /** Has to be increased when the options of the compiler change. */
    private static final int CACHE_VERSION = 1;

    /** The id of a constant that turns off the conversion of the depth when it is 0. */
    static final int CONVERT_DEPTH_CONSTANT = 100;

    /** The compiler ignores the extension that adds storage buffers to older versions. */
    private static final Pattern STORAGE_BUFFER = Pattern.compile("\\bbuffer\\s+\\w+\\s*\\{");
    private static final Pattern CONTINUED_LINE = Pattern.compile("\\\\\\r?\\n");
    private static final Pattern POINT_COORD = Pattern.compile("\\bgl_PointCoord\\b");
    private static final Pattern VERTEX_ID = Pattern.compile("\\bgl_VertexID\\b");
    private static final Pattern INSTANCE_ID = Pattern.compile("\\bgl_InstanceID\\b");
    private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(void)?\\s*\\)");
    private static final Pattern EMIT_VERTEX = Pattern.compile("\\bEmitVertex\\s*\\(\\s*\\)");
    private static final Pattern FRAG_DATA = Pattern.compile("\\bgl_FragData\\b");
    private static final Pattern FRAG_COLOR = Pattern.compile("\\bgl_FragColor\\b");
    private static final Pattern MODERN_NAMES = Pattern.compile("#\\s*define\\s+texture2D\\b");

    private static final Pattern COMMENT = Pattern.compile("//[^\\n]*|/\\*.*?\\*/", Pattern.DOTALL);
    private static final Pattern INITIALIZED_UNIFORM = Pattern.compile(
            "\\buniform\\s+(?:(?:lowp|mediump|highp)\\s+)?\\w+\\s+(\\w+)\\s*(?:\\[[^\\]]*\\]\\s*)?=([^;]*);");
    private static final Pattern MATRIX_ARRAY = Pattern.compile(
            "\\buniform\\s+((?:(?:lowp|mediump|highp)\\s+)?mat4\\s+(\\w+)\\s*\\[[^\\]]*\\])\\s*;");
    private static final Pattern CONSTRUCTOR = Pattern.compile("\\w+\\s*\\(([^()]*)\\)");

    /** Each block needs a dynamic uniform buffer, and some devices allow only 8 for all shaders. */
    private static final int MAX_MATRIX_BLOCKS = 2;

    /** The native compiler, or 0 until something is not in the cache. */
    private long compiler;
    private final VulkanCache cache;

    VulkanShaderCompiler(VulkanCache cache) {
        this.cache = cache;
    }

    /**
     * Compiles one stage.
     *
     * @param source the GLSL source
     * @param srgb true if the engine works in linear color space
     * @param convertDepth true if this stage must convert clip space depth from
     * the OpenGL to the Vulkan range
     * @return the SPIR-V module in native byte order
     */
    ByteBuffer compile(ShaderSource source, boolean srgb, boolean convertDepth) {
        String glsl = translate(source, srgb, convertDepth);
        if (!cache.isEnabled()) {
            return compile(glsl, source.getType(), source.getName());
        }
        MessageDigest digest = VulkanCache.digest();
        digest.update((CACHE_VERSION + Version.getVersion() + source.getType() + '\n' + glsl)
                .getBytes(StandardCharsets.UTF_8));
        String name = "shader-" + VulkanCache.name(digest);
        ByteBuffer code = cache.readBuffer(name);
        if (code == null) {
            code = compile(glsl, source.getType(), source.getName());
            cache.writeBuffer(name, code);
        }
        return code;
    }

    private ByteBuffer compile(String glsl, ShaderType type, String name) {
        if (compiler == MemoryUtil.NULL) {
            compiler = shaderc_compiler_initialize();
            if (compiler == MemoryUtil.NULL) {
                throw new RendererException("Unable to initialize the shader compiler");
            }
        }
        long options = shaderc_compile_options_initialize();
        ByteBuffer text = MemoryUtil.memUTF8(glsl, false);
        ByteBuffer fileName = MemoryUtil.memUTF8(name == null ? type.name() : name);
        ByteBuffer entryPoint = MemoryUtil.memUTF8("main");
        long result = MemoryUtil.NULL;
        try {
            shaderc_compile_options_set_target_env(options, shaderc_target_env_vulkan, VK_API_VERSION_1_3);
            shaderc_compile_options_set_target_spirv(options, shaderc_spirv_version_1_6);
            shaderc_compile_options_set_vulkan_rules_relaxed(options, true);
            shaderc_compile_options_set_auto_map_locations(options, true);
            shaderc_compile_options_set_auto_bind_uniforms(options, true);
            shaderc_compile_options_set_suppress_warnings(options);
            // Names are needed for reflection, and drivers optimize anyway.
            shaderc_compile_options_set_optimization_level(options, shaderc_optimization_level_zero);

            result = shaderc_compile_into_spv(compiler, text, shaderKind(type), fileName, entryPoint, options);
            if (result == MemoryUtil.NULL) {
                throw new RendererException("Out of memory while compiling " + name);
            }
            if (shaderc_result_get_compilation_status(result) != shaderc_compilation_status_success) {
                throw new RendererException("compile error in: " + name + "\n"
                        + shaderc_result_get_error_message(result) + "\n" + numberLines(glsl));
            }
            ByteBuffer bytes = shaderc_result_get_bytes(result);
            ByteBuffer copy = ByteBuffer.allocateDirect(bytes.remaining()).order(ByteOrder.nativeOrder());
            copy.put(bytes).flip();
            return copy;
        } finally {
            if (result != MemoryUtil.NULL) {
                shaderc_result_release(result);
            }
            MemoryUtil.memFree(text);
            MemoryUtil.memFree(fileName);
            MemoryUtil.memFree(entryPoint);
            shaderc_compile_options_release(options);
        }
    }

    private static int shaderKind(ShaderType type) {
        switch (type) {
            case Vertex:
                return shaderc_vertex_shader;
            case Fragment:
                return shaderc_fragment_shader;
            case Geometry:
                return shaderc_geometry_shader;
            case TessellationControl:
                return shaderc_tess_control_shader;
            case TessellationEvaluation:
                return shaderc_tess_evaluation_shader;
            case Compute:
                return shaderc_compute_shader;
            case RayGeneration:
                return shaderc_raygen_shader;
            case AnyHit:
                return shaderc_anyhit_shader;
            case ClosestHit:
                return shaderc_closesthit_shader;
            case Miss:
                return shaderc_miss_shader;
            case Callable:
                return shaderc_callable_shader;
            default:
                throw new RendererException("GLSL is not supported for the shader stage " + type);
        }
    }

    /** Adapts OpenGL GLSL to what the compiler accepts for Vulkan. */
    static String translate(ShaderSource source, boolean srgb, boolean convertDepth) {
        ShaderType type = source.getType();
        int declared = Integer.parseInt(source.getLanguage().substring("GLSL".length()));
        int version = Math.max(declared, MIN_VERSION);
        if (type == ShaderType.Compute || STORAGE_BUFFER.matcher(source.getSource()).find()) {
            version = Math.max(version, 430);
        }
        if (source.getSource().contains("GL_EXT_ray_")) {
            version = Math.max(version, 460);
        }
        // Older versions don't know continued lines, but OpenGL drivers accept them.
        String code = CONTINUED_LINE.matcher(source.getDefines() + source.getSource()).replaceAll("");

        StringBuilder sb = new StringBuilder(code.length() + 1024);
        sb.append("#version ").append(version).append(" core\n");
        sb.append("#extension GL_ARB_separate_shader_objects : enable\n");
        if (srgb) {
            sb.append("#define SRGB 1\n");
        }
        sb.append("#define ").append(type.name().toUpperCase()).append("_SHADER 1\n");
        sb.append("#define JME_VULKAN 1\n");

        if (type == ShaderType.Vertex) {
            code = VERTEX_ID.matcher(code).replaceAll("gl_VertexIndex");
            code = INSTANCE_ID.matcher(code).replaceAll("gl_InstanceIndex");
            code = separateMatrixArrays(code);
        } else if (type == ShaderType.Fragment) {
            // Images are stored bottom row first, as in OpenGL, which turns point sprites over.
            code = POINT_COORD.matcher(code).replaceAll(
                    Matcher.quoteReplacement("vec2(gl_PointCoord.x, 1.0 - gl_PointCoord.y)"));
            if (FRAG_DATA.matcher(code).find()) {
                code = FRAG_DATA.matcher(code).replaceAll("jme_FragData");
                sb.append("layout(location = 0) out vec4 jme_FragData[8];\n");
            }
        }
        if (!MODERN_NAMES.matcher(code).find()) {
            appendLegacyNames(sb, type, declared, code);
        }
        if (convertDepth) {
            sb.append("layout(constant_id = ").append(CONVERT_DEPTH_CONSTANT)
                    .append(") const bool jme_convertDepth = true;\n");
            String fix = "if (jme_convertDepth) gl_Position.z = (gl_Position.z + gl_Position.w) * 0.5;";
            if (type == ShaderType.Geometry) {
                code = EMIT_VERTEX.matcher(code).replaceAll(
                        // Stays a single statement, also between "if" and "else".
                        "do { " + fix + " EmitVertex(); } while (false)");
            } else {
                code = MAIN.matcher(code).replaceAll("void jme_main()")
                        + "\nvoid main() {\n    jme_main();\n    " + fix + "\n}\n";
            }
        }
        return sb.append(code).toString();
    }

    /**
     * Puts arrays of matrices into blocks of their own. The bones of a character are far larger
     * than all other uniforms, and stay the same for all of its parts.
     */
    private static String separateMatrixArrays(String code) {
        Matcher matcher = MATRIX_ARRAY.matcher(code);
        StringBuilder sb = new StringBuilder(code.length() + 64);
        int blocks = 0;
        while (blocks < MAX_MATRIX_BLOCKS && matcher.find()) {
            String name = matcher.group(2);
            // The compiler accepts the same uniform twice, but not the same block.
            boolean unique = Pattern.compile("\\buniform\\s[^;{]*\\b" + name + "\\b").matcher(code)
                    .results().count() == 1;
            blocks += unique ? 1 : 0;
            matcher.appendReplacement(sb, Matcher.quoteReplacement(unique
                    ? "uniform jme_Block_" + name + " { " + matcher.group(1) + "; };" : matcher.group()));
        }
        return matcher.appendTail(sb).toString();
    }

    /** Maps names that GLSL removed after version 1.20, for shaders that don't import GLSLCompat. */
    private static void appendLegacyNames(StringBuilder sb, ShaderType type, int declared, String code) {
        if (type == ShaderType.Vertex) {
            sb.append("#define attribute in\n#define varying out\n");
        } else if (type == ShaderType.Fragment) {
            sb.append("#define varying in\n");
            if (FRAG_COLOR.matcher(code).find()) {
                sb.append("out vec4 jme_FragColor;\n#define gl_FragColor jme_FragColor\n");
            }
        }
        sb.append("#define texture1D texture\n#define texture2D texture\n#define texture3D texture\n")
                .append("#define textureCube texture\n#define texture2DLod textureLod\n")
                .append("#define textureCubeLod textureLod\n#define texture2DProj textureProj\n");
        if (declared < 130) {
            sb.append("#define shadow2D(s, c) vec4(texture(s, c))\n")
                    .append("#define shadow2DProj(s, c) vec4(textureProj(s, c))\n");
        }
    }

    /**
     * Finds uniforms with an initial value, which Vulkan doesn't have.
     *
     * @return the components of each value, or null for values that are not simple constants
     */
    static Map<String, double[]> uniformDefaults(ShaderSource source) {
        String code = COMMENT.matcher(source.getSource()).replaceAll(" ");
        Map<String, double[]> result = new HashMap<>();
        Matcher matcher = INITIALIZED_UNIFORM.matcher(code);
        while (matcher.find()) {
            result.put(matcher.group(1), constant(matcher.group(2).trim()));
        }
        return result;
    }

    private static double[] constant(String text) {
        Matcher constructor = CONSTRUCTOR.matcher(text);
        String[] parts = (constructor.matches() ? constructor.group(1) : text).split(",");
        double[] result = new double[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i].trim();
            if (part.equals("true") || part.equals("false")) {
                result[i] = part.equals("true") ? 1 : 0;
            } else {
                try {
                    result[i] = Double.parseDouble(part.replaceFirst("[uU]$", ""));
                } catch (NumberFormatException exception) {
                    return null;
                }
            }
        }
        return result;
    }

    private static String numberLines(String code) {
        StringBuilder sb = new StringBuilder();
        int number = 1;
        for (String line : code.split("\n", -1)) {
            sb.append(number++).append('\t').append(line).append('\n');
        }
        return sb.toString();
    }

    void destroy() {
        if (compiler != MemoryUtil.NULL) {
            shaderc_compiler_release(compiler);
            compiler = MemoryUtil.NULL;
        }
    }
}
