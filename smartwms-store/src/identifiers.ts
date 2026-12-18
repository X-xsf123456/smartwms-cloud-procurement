export const isEmail = (value: string) => /^[^\s@]+@[^\s@]+\.[a-z]{2,63}$/i.test(value.trim())
export const isPhone = (value: string) => /^(?:\+86)?1[3-9]\d{9}$/.test(value.trim().replaceAll(' ', ''))
