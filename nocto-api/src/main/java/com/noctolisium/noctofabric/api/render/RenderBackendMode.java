package com.noctolisium.noctofabric.api.render;

/**
 * Графический бэкенд апскейлера и генератора кадров NoctoFabric (Minecraft 26.4.1).
 */
public enum RenderBackendMode {
    /**
     * Нативный Vulkan-рендерер Blaze3D (встроен в Minecraft 26.4.1) — максимальная совместимость с Sodium/Iris.
     */
    VULKAN_NATIVE,

    /**
     * Нативный Vulkan Blaze3D + DirectX 12 Interop (VK_KHR_external_memory_win32, только Windows)
     * для DX12-эксклюзивных режимов генерации кадров (DLSS FG / FSR 4 / XeSS FG) без замены рендерера Minecraft.
     */
    VULKAN_DX12_INTEROP,

    /**
     * Совместимый OpenGL-режим (только пространственные/встроенные фильтры и Native TAA).
     */
    OPENGL_COMPAT
}
