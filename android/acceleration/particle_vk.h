#pragma once
#include <vulkan/vulkan.h>
#include <stdbool.h>
#include <stdlib.h>
#include <string.h>
#include <android/log.h>

enum { max_rows = 8192, row_bytes = 80 };
typedef struct {
    VkInstance instance;
    VkPhysicalDevice gpu;
    VkDevice device;
    uint32_t family;
    VkQueue queue;
    VkBuffer buffer;
    VkDeviceMemory memory;
    void *mapped;
    VkDescriptorSetLayout set_layout;
    VkDescriptorPool pool;
    VkDescriptorSet set;
    VkPipelineLayout layout;
    VkPipeline pipeline;
    VkCommandPool commands;
    VkCommandBuffer cmd;
    VkFence fence;
} ParticleVk;

#define CHECK(expr) do { VkResult result_ = (expr); if(result_ != VK_SUCCESS){ \
    __android_log_print(ANDROID_LOG_WARN,"OrbitalVk","%s:%d Vulkan result %d",__FILE__,__LINE__,result_); \
    return false; } } while(0)
bool particle_open(ParticleVk *vk);
bool particle_pipeline(ParticleVk *vk);
void particle_close(ParticleVk *vk);
