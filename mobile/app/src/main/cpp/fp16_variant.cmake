# The pinned upstream build creates one CPU variant. Build an independent copy
# of its source targets rather than globally enabling FP16 on the fallback.
# Only ONE complete engine DSO is loaded in a process, after a baseline HWCAP probe.
function(caption_clone_fp16 original)
    get_target_property(original_dir ${original} SOURCE_DIR)
    get_target_property(original_sources ${original} SOURCES)
    set(absolute_sources)
    foreach(source IN LISTS original_sources)
        if(IS_ABSOLUTE "${source}")
            list(APPEND absolute_sources "${source}")
        else()
            list(APPEND absolute_sources "${original_dir}/${source}")
        endif()
    endforeach()
    add_library(${original}_fp16 STATIC ${absolute_sources})
    foreach(property IN ITEMS INCLUDE_DIRECTORIES INTERFACE_INCLUDE_DIRECTORIES
            COMPILE_DEFINITIONS INTERFACE_COMPILE_DEFINITIONS COMPILE_OPTIONS
            INTERFACE_COMPILE_OPTIONS COMPILE_FEATURES INTERFACE_COMPILE_FEATURES)
        get_target_property(value ${original} ${property})
        if(value)
            set_property(TARGET ${original}_fp16 PROPERTY ${property} "${value}")
        endif()
    endforeach()
    # Upstream also uses directory-scoped definitions (_GNU_SOURCE, version,
    # scheduler settings). Those are NOT included in target COMPILE_DEFINITIONS.
    get_directory_property(directory_definitions DIRECTORY "${original_dir}" COMPILE_DEFINITIONS)
    if(directory_definitions)
        target_compile_definitions(${original}_fp16 PRIVATE ${directory_definitions})
    endif()
    # Enable ONLY FP16, not dotprod/SVE/i8mm. The loader checks scalar AND SIMD FP16.
    target_compile_options(${original}_fp16 PRIVATE -O3 -march=armv8-a+fp16)
endfunction()

foreach(original IN ITEMS ggml-base ggml-cpu ggml whisper)
    caption_clone_fp16(${original})
endforeach()
# Explicit dependencies intentionally do not link any portable engine object.
# This list is tied to the pinned CPU-only upstream configuration (no OpenMP/BLAS).
target_link_libraries(ggml-base_fp16 PUBLIC Threads::Threads PRIVATE m dl)
target_link_libraries(ggml-cpu_fp16 PUBLIC ggml-base_fp16)
target_link_libraries(ggml_fp16 PUBLIC ggml-base_fp16 ggml-cpu_fp16 PRIVATE dl)
target_link_libraries(whisper_fp16 PUBLIC ggml_fp16 Threads::Threads)

add_library(caption_whisper_fp16 SHARED whisper_jni.cpp)
target_compile_options(caption_whisper_fp16 PRIVATE -O3 -march=armv8-a+fp16)
target_include_directories(caption_whisper_fp16 PRIVATE ${CAPTION_JNI_INCLUDES})
target_link_libraries(caption_whisper_fp16 PRIVATE whisper_fp16)
target_link_options(caption_whisper_fp16 PRIVATE -Wl,--exclude-libs,ALL)
if(ANDROID)
    target_link_options(caption_whisper_fp16 PRIVATE -Wl,-z,max-page-size=16384)
endif()
