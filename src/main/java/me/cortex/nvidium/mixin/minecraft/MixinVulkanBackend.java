package me.cortex.nvidium.mixin.minecraft;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.device.BackendCreationException;
import com.mojang.renderpearl.backend.vulkan.VulkanBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.VulkanPhysicalDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.mojang.renderpearl.backend.vulkan.init.VulkanFeature;
import com.mojang.renderpearl.backend.vulkan.init.VulkanPNextStruct;
import me.cortex.nvidium.Nvidium;
import me.cortex.nvidium.amd.AmdGpuCapabilities;
import me.cortex.nvidium.amd.AmdRenderMode;
import org.lwjgl.util.vma.VmaAllocatorCreateInfo;
import org.lwjgl.vulkan.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.Collection;
import java.util.Set;

import static org.lwjgl.util.vma.Vma.VMA_ALLOCATOR_CREATE_BUFFER_DEVICE_ADDRESS_BIT;

@Mixin(value = VulkanBackend.class)
public class MixinVulkanBackend {
    @Unique
    private static final FeatureSet AMD_MESH_REQUIRED = new FeatureSet(
            "AMD-Nvidium VK_EXT_mesh_shader pipeline",
            Set.of(EXTMeshShader.VK_EXT_MESH_SHADER_EXTENSION_NAME),
            Set.of(
                    new VulkanFeature(VulkanFeatureSets.VK10_FEATURES_STRUCT, "shaderInt64"),
                    new VulkanFeature(VulkanFeatureSets.VK10_FEATURES_STRUCT, "shaderInt16"),
                    new VulkanFeature(VulkanFeatureSets.VK11_FEATURES_STRUCT, "storageBuffer16BitAccess"),
                    new VulkanFeature(VulkanFeatureSets.VK11_FEATURES_STRUCT, "uniformAndStorageBuffer16BitAccess"),
                    new VulkanFeature(VulkanFeatureSets.VK12_FEATURES_STRUCT, "shaderInt8"),
                    new VulkanFeature(VulkanFeatureSets.VK12_FEATURES_STRUCT, "storageBuffer8BitAccess"),
                    new VulkanFeature(VulkanFeatureSets.VK12_FEATURES_STRUCT, "uniformAndStorageBuffer8BitAccess"),
                    new VulkanFeature(VulkanFeatureSets.VK12_FEATURES_STRUCT, "bufferDeviceAddress"),
                    new VulkanFeature(new VulkanPNextStruct(VkPhysicalDeviceMeshShaderFeaturesEXT.class), "meshShader"),
                    new VulkanFeature(new VulkanPNextStruct(VkPhysicalDeviceMeshShaderFeaturesEXT.class), "taskShader")
            )
    );

    @Unique
    private static final FeatureSet AMD_COMPUTE_MDI_REQUIRED = new FeatureSet(
            "AMD-Nvidium Vulkan Compute-MDI pipeline",
            Set.of(),
            Set.of(
                    new VulkanFeature(VulkanFeatureSets.VK10_FEATURES_STRUCT, "fragmentStoresAndAtomics"),
                    new VulkanFeature(VulkanFeatureSets.VK10_FEATURES_STRUCT, "vertexPipelineStoresAndAtomics"),
                    new VulkanFeature(VulkanFeatureSets.VK10_FEATURES_STRUCT, "multiDrawIndirect")
            )
    );

    @Unique
    private static final FeatureSet AMD_BDA_FEATURE = new FeatureSet(
            "AMD-Nvidium bufferDeviceAddress",
            Set.of(),
            Set.of(
                    new VulkanFeature(VulkanFeatureSets.VK12_FEATURES_STRUCT, "bufferDeviceAddress")
            )
    );

    @Unique
    private static final FeatureSet AMD_SPARSE_BUFFER_FEATURES = new FeatureSet(
            "AMD-Nvidium sparse buffer residency",
            Set.of(),
            Set.of(
                    new VulkanFeature(VulkanFeatureSets.VK10_FEATURES_STRUCT, "sparseBinding"),
                    new VulkanFeature(VulkanFeatureSets.VK10_FEATURES_STRUCT, "sparseResidencyBuffer")
            )
    );

    @Unique
    private static final FeatureSet AMD_SUBGROUP_CONTROL_FEATURES = new FeatureSet(
            "AMD-Nvidium VK_EXT_subgroup_size_control",
            Set.of(EXTSubgroupSizeControl.VK_EXT_SUBGROUP_SIZE_CONTROL_EXTENSION_NAME),
            Set.of(
                    new VulkanFeature(new VulkanPNextStruct(VkPhysicalDeviceSubgroupSizeControlFeaturesEXT.class), "subgroupSizeControl"),
                    new VulkanFeature(new VulkanPNextStruct(VkPhysicalDeviceSubgroupSizeControlFeaturesEXT.class), "computeFullSubgroups")
            )
    );

    @Unique
    private static final FeatureSet AMD_MEMORY_BUDGET_FEATURE = new FeatureSet(
            "AMD-Nvidium VK_EXT_memory_budget",
            Set.of(EXTMemoryBudget.VK_EXT_MEMORY_BUDGET_EXTENSION_NAME),
            Set.of()
    );

    @Unique
    private static final FeatureSet AMD_REPRESENTATIVE_FRAGMENT_FEATURE = new FeatureSet(
            "AMD-Nvidium VK_NV_representative_fragment_test",
            Set.of(NVRepresentativeFragmentTest.VK_NV_REPRESENTATIVE_FRAGMENT_TEST_EXTENSION_NAME),
            Set.of(new VulkanFeature(
                    new VulkanPNextStruct(VkPhysicalDeviceRepresentativeFragmentTestFeaturesNV.class),
                    "representativeFragmentTest"
            ))
    );

    @Unique
    private static final FeatureSet AMD_FRAGMENT_SHADER_BARYCENTRIC_FEATURE = new FeatureSet(
            "AMD-Nvidium VK_KHR_fragment_shader_barycentric",
            Set.of(KHRFragmentShaderBarycentric.VK_KHR_FRAGMENT_SHADER_BARYCENTRIC_EXTENSION_NAME),
            Set.of(new VulkanFeature(
                    new VulkanPNextStruct(VkPhysicalDeviceFragmentShaderBarycentricFeaturesKHR.class),
                    "fragmentShaderBarycentric"
            ))
    );

    @Unique
    private static final FeatureSet AMD_DRAW_INDIRECT_COUNT_FEATURE = new FeatureSet(
            "AMD-Nvidium Vulkan 1.2 drawIndirectCount",
            Set.of(),
            Set.of(new VulkanFeature(VulkanFeatureSets.VK12_FEATURES_STRUCT, "drawIndirectCount"))
    );

    @ModifyArg(
            method = "createDevice(Lcom/mojang/renderpearl/api/device/GpuDebugOptions;)Lcom/mojang/renderpearl/api/device/GpuDevice;",
            at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/vulkan/init/FeatureSet;<init>(Ljava/lang/String;Ljava/util/Collection;)V"),
            index = 1
    )
    private Collection<FeatureSet> amdNvidium$injectVulkanFeatures(Collection<FeatureSet> enabledFeatureSets, @Local VulkanPhysicalDevice physicalDevice) {
        VkPhysicalDevice vkPhys = physicalDevice.vkPhysicalDevice();
        Set<String> supportedExtensions;
        try {
            supportedExtensions = VulkanUtils.enumerateExtensions(vkPhys);
        } catch (BackendCreationException e) {
            Nvidium.LOGGER.error("Failed to enumerate Vulkan device extensions", e);
            Nvidium.DISABLE_REASON = "Failed to enumerate Vulkan device extensions: " + e.getMessage();
            return enabledFeatureSets;
        }

        try {
            boolean meshSupported = AMD_MESH_REQUIRED.isSupported(vkPhys, supportedExtensions);
            boolean computeMdiSupported = AMD_COMPUTE_MDI_REQUIRED.isSupported(vkPhys, supportedExtensions);
            boolean bdaSupported = AMD_BDA_FEATURE.isSupported(vkPhys, supportedExtensions);
            boolean sparseSupported = AMD_SPARSE_BUFFER_FEATURES.isSupported(vkPhys, supportedExtensions);
            boolean subgroupControlSupported = AMD_SUBGROUP_CONTROL_FEATURES.isSupported(vkPhys, supportedExtensions);
            boolean barycentricSupported = AMD_FRAGMENT_SHADER_BARYCENTRIC_FEATURE.isSupported(vkPhys, supportedExtensions);
            boolean repFragSupported = AMD_REPRESENTATIVE_FRAGMENT_FEATURE.isSupported(vkPhys, supportedExtensions);

            AmdGpuCapabilities caps = AmdGpuCapabilities.query(
                    vkPhys,
                    supportedExtensions,
                    meshSupported,
                    bdaSupported,
                    sparseSupported,
                    subgroupControlSupported,
                    barycentricSupported,
                    repFragSupported
            );
            Nvidium.GPU_CAPS = caps;

            Nvidium.LOGGER.info("Detected GPU: {} [vendor=0x{}, arch={}, driver={}, integrated={}, ReBAR={}, wave={} ({}..{})]",
                    caps.deviceName,
                    Integer.toHexString(caps.vendorId),
                    caps.architectureLabel,
                    caps.driverLabel,
                    caps.isIntegrated,
                    caps.hasResizableBar,
                    caps.defaultSubgroupSize,
                    caps.minSubgroupSize,
                    caps.maxSubgroupSize
            );

            AmdRenderMode requested = Nvidium.config.render_mode;
            boolean useMesh;
            if (requested == AmdRenderMode.COMPUTE_MDI) {
                useMesh = false;
            } else if (requested == AmdRenderMode.MESH_SHADER) {
                if (meshSupported) {
                    useMesh = true;
                } else {
                    Nvidium.LOGGER.warn("Mesh shader mode requested, but GPU lacks VK_EXT_mesh_shader; falling back to Vulkan Compute-MDI pipeline");
                    useMesh = false;
                }
            } else {
                useMesh = meshSupported;
            }

            if (useMesh) {
                enabledFeatureSets.add(AMD_MESH_REQUIRED);
                Nvidium.USE_MESH_SHADER_PIPELINE = true;
                Nvidium.SUPPORTS_BUFFER_DEVICE_ADDRESS = true;
                Nvidium.LOGGER.info("Activating AMD-Nvidium hardware VK_EXT_mesh_shader pipeline");
            } else if (computeMdiSupported) {
                enabledFeatureSets.add(AMD_COMPUTE_MDI_REQUIRED);
                Nvidium.USE_MESH_SHADER_PIPELINE = false;
                if (bdaSupported) {
                    enabledFeatureSets.add(AMD_BDA_FEATURE);
                    Nvidium.SUPPORTS_BUFFER_DEVICE_ADDRESS = true;
                } else {
                    Nvidium.SUPPORTS_BUFFER_DEVICE_ADDRESS = false;
                }
                Nvidium.LOGGER.info("Activating AMD-Nvidium Vulkan Compute-MDI vertex-pulling pipeline (BDA={})", Nvidium.SUPPORTS_BUFFER_DEVICE_ADDRESS);
            } else {
                Nvidium.IS_COMPATIBLE = false;
                Nvidium.IS_ENABLED = false;
                Nvidium.DISABLE_REASON = "Vulkan GPU lacks required fragmentStoresAndAtomics / multiDrawIndirect features.";
                Nvidium.LOGGER.warn("GPU does not meet minimum Vulkan Compute-MDI requirements; disabling AMD-Nvidium");
                return enabledFeatureSets;
            }

            if (caps.shouldUseSparseBuffers()) {
                enabledFeatureSets.add(AMD_SPARSE_BUFFER_FEATURES);
                Nvidium.SUPPORTS_PERSISTENT_SPARSE_ADDRESSABLE_BUFFER = true;
                Nvidium.LOGGER.info("Enabling Vulkan sparse terrain buffer residency");
            } else {
                Nvidium.SUPPORTS_PERSISTENT_SPARSE_ADDRESSABLE_BUFFER = false;
                Nvidium.LOGGER.info("Using contiguous VMA device terrain buffer arena (integrated={} / sparseSupported={})",
                        caps.isIntegrated, caps.supportsSparseResidency && caps.supportsSparseGraphicsQueue);
            }

            if (subgroupControlSupported && (caps.supportsComputeWave32Lock || caps.supportsMeshWave32Lock)) {
                enabledFeatureSets.add(AMD_SUBGROUP_CONTROL_FEATURES);
                Nvidium.SUPPORT_COMPUTE_WAVE32_LOCK = caps.supportsComputeWave32Lock;
                Nvidium.SUPPORT_MESH_WAVE32_LOCK = caps.supportsMeshWave32Lock;
                Nvidium.LOGGER.info("Enabling VK_EXT_subgroup_size_control Wave32 lock (compute={}, mesh={})",
                        caps.supportsComputeWave32Lock, caps.supportsMeshWave32Lock);
            } else {
                Nvidium.SUPPORT_COMPUTE_WAVE32_LOCK = false;
                Nvidium.SUPPORT_MESH_WAVE32_LOCK = false;
            }

            Nvidium.SUPPORT_SINGLE_WAVE32_INTRINSICS = caps.supportsSingleWave32Intrinsics;
            if (Nvidium.SUPPORT_SINGLE_WAVE32_INTRINSICS) {
                Nvidium.LOGGER.info("Enabling single-wave hardware DPP subgroup prefix intrinsics (minSubgroupSize={})", caps.minSubgroupSize);
            }

            if (AMD_MEMORY_BUDGET_FEATURE.isSupported(vkPhys, supportedExtensions)) {
                enabledFeatureSets.add(AMD_MEMORY_BUDGET_FEATURE);
                Nvidium.LOGGER.info("Enabling VK_EXT_memory_budget for live AMD VRAM / APU memory budgeting");
            }

            if (useMesh && barycentricSupported) {
                enabledFeatureSets.add(AMD_FRAGMENT_SHADER_BARYCENTRIC_FEATURE);
                Nvidium.SUPPORT_VK_KHR_fragment_shader_barycentric = true;
            } else {
                Nvidium.SUPPORT_VK_KHR_fragment_shader_barycentric = false;
            }

            if (repFragSupported) {
                enabledFeatureSets.add(AMD_REPRESENTATIVE_FRAGMENT_FEATURE);
                Nvidium.SUPPORT_NV_representative_fragment_test = true;
            } else {
                Nvidium.SUPPORT_NV_representative_fragment_test = false;
            }

            if (AMD_DRAW_INDIRECT_COUNT_FEATURE.isSupported(vkPhys, supportedExtensions)) {
                enabledFeatureSets.add(AMD_DRAW_INDIRECT_COUNT_FEATURE);
                Nvidium.SUPPORTS_DRAW_INDIRECT_COUNT = true;
                Nvidium.LOGGER.info("Enabling Vulkan 1.2 drawIndirectCount for GPU-driven Iris indirect draws");
            } else {
                Nvidium.SUPPORTS_DRAW_INDIRECT_COUNT = false;
            }

            Nvidium.SUBGROUP_SIZE = 32;
            Nvidium.IS_OPENGL = false;
            Nvidium.IS_COMPATIBLE = true;
            Nvidium.IS_ENABLED = !Nvidium.FORCE_DISABLE;
            Nvidium.DISABLE_REASON = "";
        } catch (BackendCreationException e) {
            Nvidium.LOGGER.error("Error while configuring AMD-Nvidium Vulkan features", e);
            Nvidium.IS_COMPATIBLE = false;
            Nvidium.IS_ENABLED = false;
            Nvidium.DISABLE_REASON = "Vulkan feature query failed: " + e.getMessage();
        }

        return enabledFeatureSets;
    }

    @ModifyArg(
            method = "createVma(Lorg/lwjgl/vulkan/VkDevice;)J",
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/util/vma/Vma;vmaCreateAllocator(Lorg/lwjgl/util/vma/VmaAllocatorCreateInfo;Lorg/lwjgl/PointerBuffer;)I"),
            index = 0
    )
    private static VmaAllocatorCreateInfo amdNvidium$configureVmaFlags(VmaAllocatorCreateInfo createInfo) {
        if (Nvidium.SUPPORTS_BUFFER_DEVICE_ADDRESS) {
            Nvidium.LOGGER.info("Enabling VMA_ALLOCATOR_CREATE_BUFFER_DEVICE_ADDRESS_BIT");
            createInfo.flags(createInfo.flags() | VMA_ALLOCATOR_CREATE_BUFFER_DEVICE_ADDRESS_BIT);
        }
        return createInfo;
    }
}
