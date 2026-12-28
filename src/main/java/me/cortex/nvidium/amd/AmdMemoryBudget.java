package me.cortex.nvidium.amd;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import static org.lwjgl.vulkan.EXTMemoryBudget.VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MEMORY_BUDGET_PROPERTIES_EXT;
import static org.lwjgl.vulkan.VK10.*;
import static org.lwjgl.vulkan.VK11.vkGetPhysicalDeviceMemoryProperties2;

public final class AmdMemoryBudget {
    private static final long REBAR_THRESHOLD_BYTES = 1024L * 1024L * 1024L; // >256 MiB classic PCIe BAR window

    private AmdMemoryBudget() {
    }

    /**
     * Detects whether a discrete AMD GPU exposes Smart Access Memory (Resizable BAR),
     * indicated by a DEVICE_LOCAL | HOST_VISIBLE memory heap larger than the legacy 256 MiB BAR window.
     */
    public static boolean detectResizableBar(VkPhysicalDevice physicalDevice, boolean isDiscrete) {
        if (!isDiscrete) {
            return false;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPhysicalDeviceMemoryProperties memProps = VkPhysicalDeviceMemoryProperties.calloc(stack);
            vkGetPhysicalDeviceMemoryProperties(physicalDevice, memProps);
            int typeCount = memProps.memoryTypeCount();
            int requiredFlags = VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT | VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT;
            for (int i = 0; i < typeCount; i++) {
                VkMemoryType type = memProps.memoryTypes(i);
                if ((type.propertyFlags() & requiredFlags) == requiredFlags) {
                    int heapIndex = type.heapIndex();
                    if (heapIndex >= 0 && heapIndex < memProps.memoryHeapCount()) {
                        VkMemoryHeap heap = memProps.memoryHeaps(heapIndex);
                        if ((heap.flags() & VK_MEMORY_HEAP_DEVICE_LOCAL_BIT) != 0 && heap.size() >= REBAR_THRESHOLD_BYTES) {
                            return true;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static long queryTotalDeviceLocalBytes(VkPhysicalDevice physicalDevice) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPhysicalDeviceMemoryProperties memProps = VkPhysicalDeviceMemoryProperties.calloc(stack);
            vkGetPhysicalDeviceMemoryProperties(physicalDevice, memProps);
            long largestDeviceLocal = 0L;
            int heapCount = memProps.memoryHeapCount();
            for (int i = 0; i < heapCount; i++) {
                VkMemoryHeap heap = memProps.memoryHeaps(i);
                if ((heap.flags() & VK_MEMORY_HEAP_DEVICE_LOCAL_BIT) != 0) {
                    // Use max so a separate 256 MiB non-ReBAR BAR heap is never misread as total VRAM
                    largestDeviceLocal = Math.max(largestDeviceLocal, heap.size());
                }
            }
            return largestDeviceLocal;
        }
    }

    /**
     * Computes a safe geometry cache budget in MiB for AMD discrete Radeon VRAM (with or without SAM/ReBAR)
     * as well as AMD integrated Ryzen / Steam Deck APUs.
     */
    public static long computeAutomaticBudgetMB(VkPhysicalDevice physicalDevice, AmdGpuCapabilities caps, long currentAllocatedTerrainBytes) {
        long minBudgetMB = caps != null && caps.isIntegrated ? 512L : 1024L;
        long maxIntegratedCapMB = (caps != null && caps.deviceLocalMemoryBytes >= 16L * 1024L * 1024L * 1024L) ? 6144L : 4096L;

        if (caps != null && caps.supportsMemoryBudget) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                VkPhysicalDeviceMemoryBudgetPropertiesEXT budgetProps = VkPhysicalDeviceMemoryBudgetPropertiesEXT.calloc(stack)
                        .sType(VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MEMORY_BUDGET_PROPERTIES_EXT);
                VkPhysicalDeviceMemoryProperties2 memProps2 = VkPhysicalDeviceMemoryProperties2.calloc(stack)
                        .sType$Default()
                        .pNext(budgetProps.address());

                vkGetPhysicalDeviceMemoryProperties2(physicalDevice, memProps2);
                VkPhysicalDeviceMemoryProperties baseProps = memProps2.memoryProperties();

                long bestAvailableBytes = 0L;
                long largestHeapSize = 0L;
                int heapCount = baseProps.memoryHeapCount();
                for (int i = 0; i < heapCount; i++) {
                    VkMemoryHeap heap = baseProps.memoryHeaps(i);
                    if ((heap.flags() & VK_MEMORY_HEAP_DEVICE_LOCAL_BIT) != 0 && heap.size() >= largestHeapSize) {
                        largestHeapSize = heap.size();
                        long budget = budgetProps.heapBudget(i);
                        long usage = budgetProps.heapUsage(i);
                        long freeForTerrain = Math.max(0L, budget - Math.max(0L, usage - currentAllocatedTerrainBytes));
                        bestAvailableBytes = freeForTerrain;
                    }
                }

                if (bestAvailableBytes > 0L) {
                    long availableMB = bestAvailableBytes / (1024L * 1024L);
                    if (caps.isIntegrated) {
                        long target = (availableMB * 45L) / 100L;
                        return Math.clamp(target, minBudgetMB, maxIntegratedCapMB);
                    } else {
                        long headroomMB = availableMB >= 8192L ? 1536L : 1024L;
                        long target = Math.max(minBudgetMB, availableMB - headroomMB);
                        return Math.clamp(target, minBudgetMB, 16384L);
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        long totalBytes = caps != null ? caps.deviceLocalMemoryBytes : queryTotalDeviceLocalBytes(physicalDevice);
        long totalMB = totalBytes / (1024L * 1024L);
        if (totalMB <= 0L) {
            return 2048L;
        }
        if (caps != null && caps.isIntegrated) {
            return Math.clamp(totalMB / 3L, minBudgetMB, maxIntegratedCapMB);
        }
        return Math.clamp(Math.max(minBudgetMB, (totalMB * 60L) / 100L), minBudgetMB, 16384L);
    }
}
