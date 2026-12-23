/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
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
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
/**
 * A frame graph with swappable rendering techniques.
 * <p>
 * A {@link com.jme3.renderer.framegraph.FrameGraph} is a render pipeline that is
 * made of named {@link com.jme3.renderer.framegraph.RenderSlot slots}, such as
 * lighting, bloom or tone mapping. Each slot holds a
 * {@link com.jme3.renderer.framegraph.RenderTechnique}, which can be replaced at
 * any time without touching the rest of the graph:
 * <pre>
 * FrameGraph graph = new FrameGraph(assetManager);
 * graph.setTechnique(RenderSlots.BLOOM, new MipBloom());
 * graph.setTechnique(RenderSlots.TONE_MAPPING, new FilmicToneMapping());
 * viewPort.setPipeline(graph);
 * </pre>
 * Techniques find each other's results through
 * {@link com.jme3.renderer.framegraph.FrameKey keys} instead of direct references.
 */
package com.jme3.renderer.framegraph;
