cmake_minimum_required(VERSION 3.18)

find_package(Git REQUIRED)
find_program(CARGO_EXECUTABLE cargo
  HINTS "$ENV{CARGO_HOME}/bin" "$ENV{HOME}/.cargo/bin"
  REQUIRED
)
get_filename_component(CARGO_BIN_DIR "${CARGO_EXECUTABLE}" DIRECTORY)

set(TINYASR_REPO "https://github.com/dkaraush/tinyasr.git")
set(TINYASR_COMMIT "529f4b15dcef77c7f05787aa0f056b9a29fc5dc5")
set(TINYLID_REPO "https://github.com/dkaraush/tinylid.git")
set(TINYLID_COMMIT "64739ceb84a49d2b57bf2b017ac5a70cb6659a4f")

# Sparse checkout fetches only the Rust crates (~500 KB) instead of ~650 MB of pretrained models.
function(frogram_fetch_sparse_crate name repo_url commit_sha out_var)
  set(dest "${CMAKE_CURRENT_BINARY_DIR}/_deps/${name}-src")
  set(marker "${dest}/.frogram_commit")
  set(ready FALSE)
  if(EXISTS "${marker}" AND EXISTS "${dest}/Cargo.toml")
    file(READ "${marker}" current_commit)
    string(STRIP "${current_commit}" current_commit)
    if(current_commit STREQUAL "${commit_sha}")
      set(ready TRUE)
    endif()
  endif()
  if(NOT ready)
    file(REMOVE_RECURSE "${dest}")
    file(MAKE_DIRECTORY "${dest}")
    execute_process(COMMAND "${GIT_EXECUTABLE}" init WORKING_DIRECTORY "${dest}" RESULT_VARIABLE rc)
    if(NOT rc EQUAL 0)
      message(FATAL_ERROR "Failed to init git repo for ${name}")
    endif()
    execute_process(COMMAND "${GIT_EXECUTABLE}" remote add origin "${repo_url}" WORKING_DIRECTORY "${dest}" RESULT_VARIABLE rc)
    if(NOT rc EQUAL 0)
      message(FATAL_ERROR "Failed to configure remote for ${name}")
    endif()
    execute_process(COMMAND "${GIT_EXECUTABLE}" sparse-checkout set --no-cone /Cargo.toml /LICENSE /src /include WORKING_DIRECTORY "${dest}" RESULT_VARIABLE rc)
    if(NOT rc EQUAL 0)
      message(FATAL_ERROR "Failed to configure sparse checkout for ${name}")
    endif()
    execute_process(COMMAND "${GIT_EXECUTABLE}" fetch --depth 1 --filter=blob:none origin "${commit_sha}" WORKING_DIRECTORY "${dest}" RESULT_VARIABLE rc)
    if(NOT rc EQUAL 0)
      message(FATAL_ERROR "Failed to fetch ${name} at ${commit_sha}")
    endif()
    execute_process(COMMAND "${GIT_EXECUTABLE}" checkout --force FETCH_HEAD WORKING_DIRECTORY "${dest}" RESULT_VARIABLE rc)
    if(NOT rc EQUAL 0)
      message(FATAL_ERROR "Failed to checkout ${name} at ${commit_sha}")
    endif()
    file(WRITE "${marker}" "${commit_sha}\n")
  endif()
  set(${out_var} "${dest}" PARENT_SCOPE)
endfunction()

frogram_fetch_sparse_crate(tinyasr "${TINYASR_REPO}" "${TINYASR_COMMIT}" TINYASR_DIR)
frogram_fetch_sparse_crate(tinylid "${TINYLID_REPO}" "${TINYLID_COMMIT}" TINYLID_DIR)

set(RUST_EXTRA_ENV "")
if(ANDROID_ABI STREQUAL "arm64-v8a")
  set(RUST_TARGET "aarch64-linux-android")
elseif(ANDROID_ABI STREQUAL "armeabi-v7a")
  set(RUST_TARGET "armv7-linux-androideabi")
  set(RUST_EXTRA_ENV "RUSTFLAGS=-C target-feature=+neon")
elseif(ANDROID_ABI STREQUAL "x86_64")
  set(RUST_TARGET "x86_64-linux-android")
elseif(ANDROID_ABI STREQUAL "x86")
  set(RUST_TARGET "i686-linux-android")
else()
  message(FATAL_ERROR "Unsupported ANDROID_ABI for frogram_speech: ${ANDROID_ABI}")
endif()

set(RUST_BRIDGE_LIB_RS "${CMAKE_CURRENT_SOURCE_DIR}/rust_bridge/src/lib.rs")
set(RUST_BRIDGE_MANIFEST "${CMAKE_CURRENT_BINARY_DIR}/rust_bridge/Cargo.toml")
configure_file(
  "${CMAKE_CURRENT_SOURCE_DIR}/rust_bridge/Cargo.toml.in"
  "${RUST_BRIDGE_MANIFEST}"
  @ONLY
)

set(RUST_TARGET_DIR "${CMAKE_CURRENT_BINARY_DIR}/rust_target")
set(RUST_STATICLIB "${RUST_TARGET_DIR}/${RUST_TARGET}/release/libfrogram_speech_rs.a")

add_custom_command(
  OUTPUT "${RUST_STATICLIB}"
  COMMAND "${CMAKE_COMMAND}" -E env
    "PATH=${CARGO_BIN_DIR}:$ENV{PATH}"
    "CARGO_TARGET_DIR=${RUST_TARGET_DIR}"
    ${RUST_EXTRA_ENV}
    "${CARGO_EXECUTABLE}" build --release --offline --target "${RUST_TARGET}" --manifest-path "${RUST_BRIDGE_MANIFEST}"
  DEPENDS "${RUST_BRIDGE_LIB_RS}" "${RUST_BRIDGE_MANIFEST}"
  COMMENT "Building tinyasr + tinylid Rust staticlib (${RUST_TARGET})"
  VERBATIM
)

add_custom_target(frogram_speech_rs_build DEPENDS "${RUST_STATICLIB}")
add_library(frogram_speech_rs STATIC IMPORTED GLOBAL)
set_target_properties(frogram_speech_rs PROPERTIES IMPORTED_LOCATION "${RUST_STATICLIB}")
add_dependencies(frogram_speech_rs frogram_speech_rs_build)

add_library(frogram_speech SHARED speech_jni.cpp)
target_compile_features(frogram_speech PRIVATE cxx_std_17)
target_link_libraries(frogram_speech PRIVATE frogram_speech_rs android log m)
if(ANDROID_ABI STREQUAL "arm64-v8a" OR ANDROID_ABI STREQUAL "x86_64")
  target_link_options(frogram_speech PRIVATE "-Wl,-z,max-page-size=16384")
endif()
