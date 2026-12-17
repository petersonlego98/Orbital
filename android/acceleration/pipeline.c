#include "particle_vk.h"

static const uint32_t code[] =
#include "particles.inc"
;

bool particle_pipeline(ParticleVk *vk){
    VkDevice d = vk->device;
    VkDescriptorSetLayoutBinding binding = {.binding=0,.descriptorCount=1,
        .descriptorType=VK_DESCRIPTOR_TYPE_STORAGE_BUFFER,.stageFlags=VK_SHADER_STAGE_COMPUTE_BIT};
    VkDescriptorSetLayoutCreateInfo set = {.sType=VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO,
        .bindingCount=1,.pBindings=&binding};
    CHECK(vkCreateDescriptorSetLayout(d,&set,NULL,&vk->set_layout));
    VkDescriptorPoolSize size = {VK_DESCRIPTOR_TYPE_STORAGE_BUFFER,1};
    VkDescriptorPoolCreateInfo pool = {.sType=VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO,
        .maxSets=1,.poolSizeCount=1,.pPoolSizes=&size};
    CHECK(vkCreateDescriptorPool(d,&pool,NULL,&vk->pool));
    VkDescriptorSetAllocateInfo alloc = {.sType=VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO,
        .descriptorPool=vk->pool,.descriptorSetCount=1,.pSetLayouts=&vk->set_layout};
    CHECK(vkAllocateDescriptorSets(d,&alloc,&vk->set));
    VkDescriptorBufferInfo buffer = {vk->buffer,0,VK_WHOLE_SIZE};
    VkWriteDescriptorSet write = {.sType=VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET,
        .dstSet=vk->set,.descriptorCount=1,.descriptorType=VK_DESCRIPTOR_TYPE_STORAGE_BUFFER,.pBufferInfo=&buffer};
    vkUpdateDescriptorSets(d,1,&write,0,NULL);
    VkPushConstantRange range = {VK_SHADER_STAGE_COMPUTE_BIT,0,sizeof(uint32_t)};
    VkPipelineLayoutCreateInfo layout = {.sType=VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO,
        .setLayoutCount=1,.pSetLayouts=&vk->set_layout,.pushConstantRangeCount=1,.pPushConstantRanges=&range};
    CHECK(vkCreatePipelineLayout(d,&layout,NULL,&vk->layout));
    VkShaderModuleCreateInfo shader = {.sType=VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO,
        .codeSize=sizeof(code),.pCode=code};
    VkShaderModule module;
    CHECK(vkCreateShaderModule(d,&shader,NULL,&module));
    VkComputePipelineCreateInfo info = {.sType=VK_STRUCTURE_TYPE_COMPUTE_PIPELINE_CREATE_INFO,
        .layout=vk->layout,.stage={.sType=VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO,
            .stage=VK_SHADER_STAGE_COMPUTE_BIT,.module=module,.pName="main"}};
    VkResult result = vkCreateComputePipelines(d,VK_NULL_HANDLE,1,&info,NULL,&vk->pipeline);
    vkDestroyShaderModule(d,module,NULL);
    CHECK(result);
    return true;
}
