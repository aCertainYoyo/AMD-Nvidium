package me.cortex.nvidium.amd;

import me.cortex.nvidium.Nvidium;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import java.nio.IntBuffer;
import java.util.Locale;
import java.util.Set;

import static org.lwjgl.vulkan.EXTMeshShader.VK_SHADER_STAGE_MESH_BIT_EXT;
import static org.lwjgl.vulkan.VK10.*;
import static org.lwjgl.vulkan.VK11.VK_SUBGROUP_FEATURE_ARITHMETIC_BIT;
import static org.lwjgl.vulkan.VK11.VK_SUBGROUP_FEATURE_SHUFFLE_BIT;
import static org.lwjgl.vulkan.VK11.vkGetPhysicalDeviceProperties2;
import static org.lwjgl.vulkan.VK12.VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DRIVER_PROPERTIES;
import static org.lwjgl.vulkan.VK13.VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SUBGROUP_SIZE_CONTROL_PROPERTIES;

public final class AmdGpuCapabilities {
    public static final int AMD_VENDOR_ID = 0x1002;

    public final int vendorId;
    public final int deviceId;
    public final int deviceType;
    public final String deviceName;
    public final String driverLabel;
    public final boolean isAmd;
    public final boolean isIntegrated;
    public final boolean hasResizableBar;
    public final String architectureLabel;

    public final int defaultSubgroupSize;
    public final int minSubgroupSize;
    public final int maxSubgroupSize;
    public final int supportedSubgroupOperations;
    public final int requiredSubgroupSizeStages;
    public final boolean supportsComputeWave32Lock;
    public final boolean supportsMeshWave32Lock;
    public final boolean supportsSingleWave32Intrinsics;

    public final boolean supportsMeshShader;
    public final boolean supportsBufferDeviceAddress;
    public final boolean supportsSparseResidency;
    public final boolean supportsSparseGraphicsQueue;
    public final boolean supportsMemoryBudget;
    public final boolean supportsFragmentBarycentric;
    public final boolean supportsRepresentativeFragmentTest;

    public final long maxStorageBufferRange;
    public final long maxTexelBufferElements;
    public final long deviceLocalMemoryBytes;

    private AmdGpuCapabilities(
            int vendorId,
            int deviceId,
            int deviceType,
            String deviceName,
            String driverLabel,
            boolean hasResizableBar,
            int defaultSubgroupSize,
            int minSubgroupSize,
            int maxSubgroupSize,
            int supportedSubgroupOperations,
            int requiredSubgroupSizeStages,
            boolean supportsSubgroupSizeControlExt,
            boolean supportsMeshShader,
            boolean supportsBufferDeviceAddress,
            boolean supportsSparseResidency,
            boolean supportsSparseGraphicsQueue,
            boolean supportsMemoryBudget,
            boolean supportsFragmentBarycentric,
            boolean supportsRepresentativeFragmentTest,
            long maxStorageBufferRange,
            long maxTexelBufferElements,
            long deviceLocalMemoryBytes
    ) {
        this.vendorId = vendorId;
        this.deviceId = deviceId;
        this.deviceType = deviceType;
        this.deviceName = deviceName;
        this.driverLabel = driverLabel;
        this.isAmd = vendorId == AMD_VENDOR_ID;
        this.isIntegrated = deviceType == VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU;
        this.hasResizableBar = hasResizableBar;

        this.defaultSubgroupSize = defaultSubgroupSize > 0 ? defaultSubgroupSize : 64;
        this.minSubgroupSize = minSubgroupSize > 0 ? minSubgroupSize : this.defaultSubgroupSize;
        this.maxSubgroupSize = maxSubgroupSize > 0 ? maxSubgroupSize : this.defaultSubgroupSize;
        this.supportedSubgroupOperations = supportedSubgroupOperations;
        this.requiredSubgroupSizeStages = requiredSubgroupSizeStages;

        this.architectureLabel = classifyArchitecture(
                vendorId,
                deviceType,
                deviceName,
                this.minSubgroupSize,
                supportsMeshShader
        );

        boolean canLockWave32 = supportsSubgroupSizeControlExt
                && this.minSubgroupSize <= 32
                && this.maxSubgroupSize >= 32;
        this.supportsComputeWave32Lock = canLockWave32
                && (this.requiredSubgroupSizeStages & VK_SHADER_STAGE_COMPUTE_BIT) != 0;
        this.supportsMeshWave32Lock = canLockWave32
                && supportsMeshShader
                && (this.requiredSubgroupSizeStages & VK_SHADER_STAGE_MESH_BIT_EXT) != 0;

        // Every AMD GPU (GCN Wave64 and RDNA Wave32/Wave64) has minSubgroupSize >= 32, so all 32 lanes
        // of local_size_x = 32 fit inside a single hardware wave and can use zero-LDS DPP subgroupExclusiveAdd.
        int requiredOps = VK_SUBGROUP_FEATURE_ARITHMETIC_BIT | VK_SUBGROUP_FEATURE_SHUFFLE_BIT;
        this.supportsSingleWave32Intrinsics = this.minSubgroupSize >= 32
                && (this.supportedSubgroupOperations & requiredOps) == requiredOps;

        this.supportsMeshShader = supportsMeshShader;
        this.supportsBufferDeviceAddress = supportsBufferDeviceAddress;
        this.supportsSparseResidency = supportsSparseResidency;
        this.supportsSparseGraphicsQueue = supportsSparseGraphicsQueue;
        this.supportsMemoryBudget = supportsMemoryBudget;
        this.supportsFragmentBarycentric = supportsFragmentBarycentric;
        this.supportsRepresentativeFragmentTest = supportsRepresentativeFragmentTest;
        this.maxStorageBufferRange = maxStorageBufferRange;
        this.maxTexelBufferElements = maxTexelBufferElements > 0 ? maxTexelBufferElements : 65_536L;
        this.deviceLocalMemoryBytes = deviceLocalMemoryBytes;
    }

    public static AmdGpuCapabilities query(
            VkPhysicalDevice physicalDevice,
            Set<String> supportedExtensions,
            boolean supportsMeshFeatures,
            boolean supportsBdaFeature,
            boolean supportsSparseFeatures,
            boolean supportsSubgroupControlFeatures,
            boolean supportsBarycentricFeature,
            boolean supportsRepresentativeFragFeature
    ) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPhysicalDeviceDriverProperties driverProps = VkPhysicalDeviceDriverProperties.calloc(stack)
                    .sType(VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DRIVER_PROPERTIES);

            VkPhysicalDeviceSubgroupSizeControlProperties subgroupControlProps = VkPhysicalDeviceSubgroupSizeControlProperties.calloc(stack)
                    .sType(VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SUBGROUP_SIZE_CONTROL_PROPERTIES)
                    .pNext(driverProps.address());

            VkPhysicalDeviceSubgroupProperties subgroupProps = VkPhysicalDeviceSubgroupProperties.calloc(stack)
                    .sType$Default()
                    .pNext(subgroupControlProps.address());

            VkPhysicalDeviceProperties2 props2 = VkPhysicalDeviceProperties2.calloc(stack)
                    .sType$Default()
                    .pNext(subgroupProps.address());

            vkGetPhysicalDeviceProperties2(physicalDevice, props2);

            VkPhysicalDeviceProperties coreProps = props2.properties();
            int vendorId = coreProps.vendorID();
            int deviceId = coreProps.deviceID();
            int deviceType = coreProps.deviceType();
            String deviceName = coreProps.deviceNameString();
            String driverName = driverProps.driverNameString();
            String driverInfo = driverProps.driverInfoString();
            String driverLabel = (driverName != null && !driverName.isBlank())
                    ? (driverInfo != null && !driverInfo.isBlank() ? driverName + " " + driverInfo : driverName)
                    : "Vulkan";

            long maxSsboRange = Integer.toUnsignedLong(coreProps.limits().maxStorageBufferRange());
            long maxTexelElements = Integer.toUnsignedLong(coreProps.limits().maxTexelBufferElements());

            boolean hasSparseGraphicsQueue = checkHasSparseGraphicsQueue(physicalDevice, stack);
            boolean hasReBar = AmdMemoryBudget.detectResizableBar(physicalDevice, deviceType == VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU);
            long deviceLocalBytes = AmdMemoryBudget.queryTotalDeviceLocalBytes(physicalDevice);
            boolean hasMemoryBudget = supportedExtensions.contains(EXTMemoryBudget.VK_EXT_MEMORY_BUDGET_EXTENSION_NAME);

            return new AmdGpuCapabilities(
                    vendorId,
                    deviceId,
                    deviceType,
                    deviceName,
                    driverLabel,
                    hasReBar,
                    subgroupProps.subgroupSize(),
                    subgroupControlProps.minSubgroupSize(),
                    subgroupControlProps.maxSubgroupSize(),
                    subgroupProps.supportedOperations(),
                    subgroupControlProps.requiredSubgroupSizeStages(),
                    supportsSubgroupControlFeatures,
                    supportsMeshFeatures,
                    supportsBdaFeature,
                    supportsSparseFeatures,
                    hasSparseGraphicsQueue,
                    hasMemoryBudget,
                    supportsBarycentricFeature,
                    supportsRepresentativeFragFeature,
                    maxSsboRange,
                    maxTexelElements,
                    deviceLocalBytes
            );
        }
    }

    public static boolean checkHasSparseGraphicsQueue(VkPhysicalDevice physicalDevice, MemoryStack stack) {
        IntBuffer countBuf = stack.callocInt(1);
        vkGetPhysicalDeviceQueueFamilyProperties(physicalDevice, countBuf, null);
        int count = countBuf.get(0);
        if (count <= 0) {
            return false;
        }
        VkQueueFamilyProperties.Buffer families = VkQueueFamilyProperties.calloc(count, stack);
        vkGetPhysicalDeviceQueueFamilyProperties(physicalDevice, countBuf, families);
        int required = VK_QUEUE_GRAPHICS_BIT | VK_QUEUE_COMPUTE_BIT | VK_QUEUE_SPARSE_BINDING_BIT;
        for (int i = 0; i < count; i++) {
            if ((families.get(i).queueFlags() & required) == required && families.get(i).queueCount() > 0) {
                return true;
            }
        }
        return false;
    }

    public boolean shouldUseSparseBuffers() {
        if (Nvidium.config.disable_sparse_buffers) {
            return false;
        }
        if (!supportsSparseResidency || !supportsSparseGraphicsQueue || !Nvidium.USE_MESH_SHADER_PIPELINE) {
            return false;
        }
        // On integrated AMD Radeon APUs sharing UMA system RAM, avoid sparse page-table overhead
        // unless explicitly requested via -Damdnvidium.forceSparse=true.
        if (isIntegrated && !Boolean.getBoolean("amdnvidium.forceSparse")) {
            return false;
        }
        return true;
    }

    public String waveModeBadge() {
        if (supportsComputeWave32Lock || supportsMeshWave32Lock) {
            return "Wave32";
        }
        if (minSubgroupSize >= 64) {
            return "Wave64";
        }
        return "Wave" + defaultSubgroupSize;
    }

    private static String classifyArchitecture(int vendorId, int deviceType, String name, int minSubgroupSize, boolean meshShader) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (vendorId == AMD_VENDOR_ID) {
            if (lower.contains("9070") || lower.contains("9060") || lower.contains("navi 48") || lower.contains("navi 44") || lower.contains("rdna 4") || lower.contains("rdna4")) {
                return "AMD RDNA 4 (Navi 4x)";
            }
            if (lower.contains("890m") || lower.contains("880m") || lower.contains("8060s") || lower.contains("8050s") || lower.contains("strix") || lower.contains("krackan") || lower.contains("rdna 3.5")) {
                return "AMD RDNA 3.5 (Ryzen AI APU)";
            }
            if (lower.contains("7900") || lower.contains("7800") || lower.contains("7700") || lower.contains("7600")
                    || lower.contains("780m") || lower.contains("760m") || lower.contains("740m")
                    || lower.contains("navi 31") || lower.contains("navi 32") || lower.contains("navi 33")
                    || lower.contains("phoenix") || lower.contains("hawk point") || lower.contains("rdna 3") || lower.contains("rdna3")) {
                return deviceType == VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU
                        ? "AMD RDNA 3 (Navi 3x Discrete)"
                        : "AMD RDNA 3 (Integrated APU)";
            }
            if (lower.contains("6950") || lower.contains("6900") || lower.contains("6800") || lower.contains("6750") || lower.contains("6700")
                    || lower.contains("6650") || lower.contains("6600") || lower.contains("6500") || lower.contains("6400")
                    || lower.contains("680m") || lower.contains("660m") || lower.contains("van gogh") || lower.contains("0405")
                    || lower.contains("navi 21") || lower.contains("navi 22") || lower.contains("navi 23") || lower.contains("navi 24")
                    || lower.contains("rdna 2") || lower.contains("rdna2")) {
                return deviceType == VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU
                        ? "AMD RDNA 2 (Navi 2x Discrete)"
                        : "AMD RDNA 2 (Integrated APU)";
            }
            if (lower.contains("5700") || lower.contains("5600") || lower.contains("5500") || lower.contains("5300")
                    || lower.contains("navi 10") || lower.contains("navi 12") || lower.contains("navi 14") || lower.contains("rdna 1")) {
                return "AMD RDNA 1 (Navi 1x)";
            }
            if (lower.contains("vega") || lower.contains("radeon vii") || lower.contains("renoir") || lower.contains("cezanne") || lower.contains("barcelo") || lower.contains("picasso")) {
                return deviceType == VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU
                        ? "AMD GCN 5 / Vega (Wave64)"
                        : "AMD Vega Integrated APU (Wave64)";
            }
            if (lower.contains("rx 590") || lower.contains("rx 580") || lower.contains("rx 570") || lower.contains("rx 560") || lower.contains("rx 550")
                    || lower.contains("rx 480") || lower.contains("rx 470") || lower.contains("rx 460")
                    || lower.contains("polaris") || lower.contains("ellesmere") || lower.contains("baffin")) {
                return "AMD GCN 4 / Polaris (Wave64)";
            }
            if (meshShader) {
                return deviceType == VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU
                        ? "AMD RDNA 2+ Discrete"
                        : "AMD RDNA 2+ Integrated APU";
            }
            return minSubgroupSize >= 64 ? "AMD GCN / Vega (Wave64)" : "AMD RDNA 1 (Wave32/64)";
        }
        return meshShader ? "Vulkan Mesh-Capable GPU" : "Vulkan Compute-MDI GPU";
    }
}
