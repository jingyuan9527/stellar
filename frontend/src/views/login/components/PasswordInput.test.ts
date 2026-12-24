import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import PasswordInput from './PasswordInput.vue'

describe('PasswordInput', () => {
  it('toggles between password and text', async () => {
    const wrapper = mount(PasswordInput, {
      props: { id: 'password', autocomplete: 'current-password', modelValue: 'secret' },
    })
    const input = wrapper.find('input')
    expect(input.attributes('type')).toBe('password')
    await wrapper.find('button').trigger('click')
    expect(input.attributes('type')).toBe('text')
  })
})
