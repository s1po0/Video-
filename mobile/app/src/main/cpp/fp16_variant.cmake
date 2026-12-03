# The pinned upstream build creates one CPU variant. Build an independent copy
# of its source targets rather than globally enabling FP16 on the fallback.
# Only ONE complete engine DSO is loaded in a process, after a baseline HWCAP probe.
function(caption_clone_fp16 original suffix isa)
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
    add_library(${original}_${suffix} STATIC ${absolute_sources})
    foreach(property IN ITEMS INCLUDE_DIRECTORIES INTERFACE_INCLUDE_DIRECTORIES
            COMPILE_DEFINITIONS INTERFACE_COMPILE_DEFINITIONS COMPILE_OPTIONS
            INTERFACE_COMPILE_OPTIONS COMPILE_FEATURES INTERFACE_COMPILE_FEATURES)
        get_target_property(value ${original} ${property})
        if(value)
            set_property(TARGET ${original}_${suffix} PROPERTY ${property} "${value}")
        endif()
    endforeach()
    # Upstream also uses directory-scoped definitions (_GNU_SOURCE, version,
    # scheduler settings). Those are NOT included in target COMPILE_DEFINITIONS.
    get_directory_property(directory_definitions DIRECTORY "${original_dir}" COMPILE_DEFINITIONS)
    if(directory_definitions)
        target_compile_definitions(${original}_${suffix} PRIVATE ${directory_definitions})
    endif()
    # Each isolated engine receives only the ISA flags required by its runtime gate.
    target_compile_options(${original}_${suffix} PRIVATE -O3 ${isa})
endfunction()

function(caption_engine_variant suffix isa)
    foreach(original IN ITEMS ggml-base ggml-cpu ggml whisper)
        caption_clone_fp16(${original} ${suffix} ${isa})
    endforeach()
    target_link_libraries(ggml-base_${suffix} PUBLIC Threads::Threads PRIVATE m dl)
    target_link_libraries(ggml-cpu_${suffix} PUBLIC ggml-base_${suffix})
    target_link_libraries(ggml_${suffix} PUBLIC ggml-base_${suffix} ggml-cpu_${suffix} PRIVATE dl)
    target_link_libraries(whisper_${suffix} PUBLIC ggml_${suffix} Threads::Threads)
    add_library(caption_whisper_${suffix} SHARED whisper_jni.cpp)
    target_compile_options(caption_whisper_${suffix} PRIVATE -O3 ${isa})
    target_include_directories(caption_whisper_${suffix} PRIVATE ${CAPTION_JNI_INCLUDES})
    target_link_libraries(caption_whisper_${suffix} PRIVATE whisper_${suffix})
    target_link_options(caption_whisper_${suffix} PRIVATE -Wl,--exclude-libs,ALL)
    if(ANDROID)
        target_link_options(caption_whisper_${suffix} PRIVATE -Wl,-z,max-page-size=16384)
    endif()
endfunction()
caption_engine_variant(fp16 -march=armv8-a+fp16)
# Integer matrix kernels for quantized weights. Never select without both HWCAP banks.
caption_engine_variant(i8mm -march=armv8-a+fp16+dotprod+i8mm)
