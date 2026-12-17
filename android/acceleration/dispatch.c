#include "particle_vk.h"
#include <jni.h>

static bool compute(ParticleVk *vk, void *rows, uint32_t count){
    VkCommandBuffer cmd = vk->cmd;
    VkCommandBufferBeginInfo begin = {.sType=VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO,
        .flags=VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT};
    memcpy(vk->mapped,rows,count*row_bytes);
    CHECK(vkBeginCommandBuffer(cmd,&begin));
    vkCmdBindPipeline(cmd,VK_PIPELINE_BIND_POINT_COMPUTE,vk->pipeline);
    vkCmdBindDescriptorSets(cmd,VK_PIPELINE_BIND_POINT_COMPUTE,vk->layout,0,1,&vk->set,0,NULL);
    vkCmdPushConstants(cmd,vk->layout,VK_SHADER_STAGE_COMPUTE_BIT,0,sizeof(count),&count);
    vkCmdDispatch(cmd,(count+63)/64,1,1);
    VkMemoryBarrier barrier = {.sType=VK_STRUCTURE_TYPE_MEMORY_BARRIER,
        .srcAccessMask=VK_ACCESS_SHADER_WRITE_BIT,.dstAccessMask=VK_ACCESS_HOST_READ_BIT};
    vkCmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,VK_PIPELINE_STAGE_HOST_BIT,
        0,1,&barrier,0,NULL,0,NULL);
    CHECK(vkEndCommandBuffer(cmd));
    VkSubmitInfo submit = {.sType=VK_STRUCTURE_TYPE_SUBMIT_INFO,.commandBufferCount=1,.pCommandBuffers=&cmd};
    CHECK(vkResetFences(vk->device,1,&vk->fence));
    CHECK(vkQueueSubmit(vk->queue,1,&submit,vk->fence));
    CHECK(vkWaitForFences(vk->device,1,&vk->fence,VK_TRUE,1000000000ULL));
    memcpy(rows,vk->mapped,count*row_bytes);
    return true;
}

JNIEXPORT jlong JNICALL Java_orbital_android_acceleration_VulkanParticles_open(JNIEnv *env, jclass cls){
    ParticleVk *vk = calloc(1,sizeof(*vk));
    if(vk && particle_open(vk)) return (jlong)(intptr_t)vk;
    __android_log_print(ANDROID_LOG_WARN,"OrbitalVk","Particle device unavailable");
    particle_close(vk);
    return 0;
}

JNIEXPORT jboolean JNICALL Java_orbital_android_acceleration_VulkanParticles_dispatch(
    JNIEnv *env, jclass cls, jlong handle, jobject buffer, jint count){
    if(!handle || !buffer || count <= 0 || count > max_rows ||
       (*env)->GetDirectBufferCapacity(env,buffer) < count*row_bytes) return JNI_FALSE;
    void *rows = (*env)->GetDirectBufferAddress(env,buffer);
    return rows && compute((ParticleVk*)(intptr_t)handle,rows,count);
}

JNIEXPORT void JNICALL Java_orbital_android_acceleration_VulkanParticles_destroy(JNIEnv *env, jclass cls, jlong handle){
    particle_close((ParticleVk*)(intptr_t)handle);
}
