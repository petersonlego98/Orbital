#include "particle_vk.h"

static bool find_queue(ParticleVk *vk){
    uint32_t count = 0;
    CHECK(vkEnumeratePhysicalDevices(vk->instance, &count, NULL));
    if(!count || count > 16){
        __android_log_print(ANDROID_LOG_WARN,"OrbitalVk","Device count %u",count);
        return false;
    }
    VkPhysicalDevice devices[16];
    CHECK(vkEnumeratePhysicalDevices(vk->instance, &count, devices));
    for(uint32_t i = 0; i < count; i++){
        VkQueueFamilyProperties queues[32];
        uint32_t n = 0;
        vkGetPhysicalDeviceQueueFamilyProperties(devices[i], &n, NULL);
        if(n > 32) n = 32;
        vkGetPhysicalDeviceQueueFamilyProperties(devices[i], &n, queues);
        for(uint32_t j = 0; j < n; j++){
            if(queues[j].queueFlags & VK_QUEUE_COMPUTE_BIT){
                vk->gpu = devices[i];
                vk->family = j;
                return true;
            }
        }
    }
    return false;
}

static bool storage(ParticleVk *vk){
    VkBufferCreateInfo info = {.sType=VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO,
        .size=max_rows*row_bytes, .usage=VK_BUFFER_USAGE_STORAGE_BUFFER_BIT};
    CHECK(vkCreateBuffer(vk->device, &info, NULL, &vk->buffer));
    VkMemoryRequirements req;
    VkPhysicalDeviceMemoryProperties props;
    vkGetBufferMemoryRequirements(vk->device, vk->buffer, &req);
    vkGetPhysicalDeviceMemoryProperties(vk->gpu, &props);
    VkMemoryPropertyFlags flags = VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT;
    for(uint32_t i=0; i<props.memoryTypeCount; i++){
        if(!(req.memoryTypeBits & (1u<<i)) || (props.memoryTypes[i].propertyFlags & flags)!=flags) continue;
        VkMemoryAllocateInfo alloc = {.sType=VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO,
            .allocationSize=req.size, .memoryTypeIndex=i};
        CHECK(vkAllocateMemory(vk->device,&alloc,NULL,&vk->memory));
        CHECK(vkBindBufferMemory(vk->device,vk->buffer,vk->memory,0));
        CHECK(vkMapMemory(vk->device,vk->memory,0,req.size,0,&vk->mapped));
        return true;
    }
    return false;
}

bool particle_open(ParticleVk *vk){
    VkApplicationInfo app = {.sType=VK_STRUCTURE_TYPE_APPLICATION_INFO,.pApplicationName="Orbital",
        .applicationVersion=1,.pEngineName="Orbital",.apiVersion=VK_API_VERSION_1_0};
    VkInstanceCreateInfo instance = {.sType=VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO,.pApplicationInfo=&app};
    CHECK(vkCreateInstance(&instance,NULL,&vk->instance));
    if(!find_queue(vk)){
        __android_log_print(ANDROID_LOG_WARN,"OrbitalVk","No compute queue");
        return false;
    }
    float priority = 1.f;
    VkDeviceQueueCreateInfo queue = {.sType=VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO,
        .queueFamilyIndex=vk->family,.queueCount=1,.pQueuePriorities=&priority};
    VkDeviceCreateInfo device = {.sType=VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO,
        .queueCreateInfoCount=1,.pQueueCreateInfos=&queue};
    CHECK(vkCreateDevice(vk->gpu,&device,NULL,&vk->device));
    vkGetDeviceQueue(vk->device,vk->family,0,&vk->queue);
    VkCommandPoolCreateInfo pool = {.sType=VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO,
        .queueFamilyIndex=vk->family,.flags=VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT};
    CHECK(vkCreateCommandPool(vk->device,&pool,NULL,&vk->commands));
    VkCommandBufferAllocateInfo cmd = {.sType=VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO,
        .commandPool=vk->commands,.commandBufferCount=1,.level=VK_COMMAND_BUFFER_LEVEL_PRIMARY};
    CHECK(vkAllocateCommandBuffers(vk->device,&cmd,&vk->cmd));
    VkFenceCreateInfo fence = {.sType=VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
    CHECK(vkCreateFence(vk->device,&fence,NULL,&vk->fence));
    if(!storage(vk)){
        __android_log_print(ANDROID_LOG_WARN,"OrbitalVk","No coherent storage");
        return false;
    }
    return particle_pipeline(vk);
}

void particle_close(ParticleVk *vk){
    if(!vk) return;
    VkDevice d = vk->device;
    if(d){
        vkDeviceWaitIdle(d);
        vkDestroyFence(d,vk->fence,NULL);
        vkDestroyCommandPool(d,vk->commands,NULL);
        vkDestroyPipeline(d,vk->pipeline,NULL);
        vkDestroyPipelineLayout(d,vk->layout,NULL);
        vkDestroyDescriptorPool(d,vk->pool,NULL);
        vkDestroyDescriptorSetLayout(d,vk->set_layout,NULL);
        if(vk->mapped) vkUnmapMemory(d,vk->memory);
        vkDestroyBuffer(d,vk->buffer,NULL);
        vkFreeMemory(d,vk->memory,NULL);
        vkDestroyDevice(d,NULL);
    }
    if(vk->instance) vkDestroyInstance(vk->instance,NULL);
    free(vk);
}
