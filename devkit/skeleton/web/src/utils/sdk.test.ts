/**
 * Copyright 2025-2026 DJI. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import { afterEach, describe, expect, it } from 'vitest'
import { injectLink, removeClassesByPrefix, removeInjectedLinks, removeInlineCssVars } from './sdk'

const DEVICE_SDK_PATH = '/paasjs-demo/device-manager-sdk/'

afterEach(() => {
  document.head.innerHTML = ''
  document.documentElement.className = ''
  document.body.className = ''
  document.documentElement.removeAttribute('style')
  document.body.removeAttribute('style')
})

describe('removeInjectedLinks', () => {
  it('removeInjectedLinks_shouldRemoveOnlyMatchingLinks_whenHrefContainsPart', () => {
    injectLink(`http://fh2${DEVICE_SDK_PATH}index.css`)
    injectLink(`http://fh2${DEVICE_SDK_PATH}ant-theme/light.css`)
    injectLink('http://fh2/paasjs-demo/wayline-edit-sdk/index.css')

    const removed = removeInjectedLinks(DEVICE_SDK_PATH)

    expect(removed).toEqual([
      `http://fh2${DEVICE_SDK_PATH}index.css`,
      `http://fh2${DEVICE_SDK_PATH}ant-theme/light.css`,
    ])
    const remaining = Array.from(document.querySelectorAll('link')).map((l) => l.href)
    expect(remaining).toEqual(['http://fh2/paasjs-demo/wayline-edit-sdk/index.css'])
  })

  it('removeInjectedLinks_shouldReturnEmpty_whenNoMatch', () => {
    injectLink('http://fh2/paasjs-demo/wayline-edit-sdk/index.css')

    expect(removeInjectedLinks(DEVICE_SDK_PATH)).toEqual([])
  })

  it('injectLink_shouldInjectAgain_afterRemoved', () => {
    const href = `http://fh2${DEVICE_SDK_PATH}index.css`
    injectLink(href)
    removeInjectedLinks(DEVICE_SDK_PATH)

    injectLink(href)

    expect(document.querySelectorAll('link').length).toBe(1)
  })
})

describe('removeInlineCssVars', () => {
  it('removeInlineCssVars_shouldRemoveOnlyMatchingVars_whenPrefixGiven', () => {
    document.body.style.setProperty('--udm-bg-primary-default', '#fff')
    document.body.style.setProperty('--fh2-model-content-bg-color', '#fff')
    document.body.style.setProperty('--keep-me', 'red')
    document.body.style.color = 'blue'

    const removed = removeInlineCssVars(document.body, ['--udm-', '--fh2-'])

    expect(removed).toEqual({
      '--udm-bg-primary-default': '#fff',
      '--fh2-model-content-bg-color': '#fff',
    })
    expect(document.body.style.getPropertyValue('--udm-bg-primary-default')).toBe('')
    expect(document.body.style.getPropertyValue('--fh2-model-content-bg-color')).toBe('')
    expect(document.body.style.getPropertyValue('--keep-me')).toBe('red')
    expect(document.body.style.color).toBe('blue')
  })

  it('removeInlineCssVars_shouldKeepFh2Vars_whenOnlyUdmPrefixGiven', () => {
    const html = document.documentElement
    html.style.setProperty('--udm-bg-primary-default', '#fff')
    html.style.setProperty('--fh2-primary-color', '#2d8cf0')

    removeInlineCssVars(html, ['--udm-'])

    expect(html.style.getPropertyValue('--udm-bg-primary-default')).toBe('')
    expect(html.style.getPropertyValue('--fh2-primary-color')).toBe('#2d8cf0')
  })

  it('removeInlineCssVars_shouldNotThrow_whenNoInlineStyle', () => {
    expect(() => removeInlineCssVars(document.body, ['--udm-'])).not.toThrow()
  })
})

describe('removeClassesByPrefix', () => {
  it('removeClassesByPrefix_shouldStripPrefixedClassesAndReturnThem', () => {
    document.body.classList.add('udm-theme-light', 'keep-body')

    const removed = removeClassesByPrefix(document.body, 'udm-theme-')

    expect(removed).toEqual(['udm-theme-light'])
    expect(Array.from(document.body.classList)).toEqual(['keep-body'])
  })

  it('removeClassesByPrefix_shouldReturnEmptyAndNotThrow_whenNoMatchingClass', () => {
    document.body.classList.add('other')

    expect(removeClassesByPrefix(document.body, 'udm-theme-')).toEqual([])
    expect(Array.from(document.body.classList)).toEqual(['other'])
  })
})
