IrisLite v0.1.0-alpha.1
Experimental Iris Vulkan pack.
Sources: IrisBloom-v2, IrisDusk, IrisHandLight-v2.
Bloom composite passes unchanged; hand light and grading fused in final.
Dusk strength reduced from 0.70 to 0.30 to preserve light colors.
Hand light is applied after bloom and does not feed bloom extraction.
Requires combined composite and depth/hand-light support.
ZIP structure checked; GLSL compilation and GPU execution not verified.
