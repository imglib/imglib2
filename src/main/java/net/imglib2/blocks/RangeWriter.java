/*-
 * #%L
 * ImgLib2: a general-purpose, multidimensional image processing library.
 * %%
 * Copyright (C) 2009 - 2026 Tobias Pietzsch, Stephan Preibisch, Stephan Saalfeld,
 * John Bogovic, Albert Cardona, Barry DeZonia, Christian Dietz, Jan Funke,
 * Aivar Grislis, Jonathan Hale, Grant Harris, Stefan Helfrich, Mark Hiner,
 * Martin Horn, Steffen Jaensch, Lee Kamentsky, Larry Lindsey, Melissa Linkert,
 * Mark Longair, Brian Northan, Nick Perry, Curtis Rueden, Johannes Schindelin,
 * Jean-Yves Tinevez and Michael Zinsmaier.
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */
package net.imglib2.blocks;

import net.imglib2.img.NativeImg;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.cell.AbstractCellImg;
import net.imglib2.img.planar.PlanarImg;

/**
 * {@code RangeWriter} does the actual copying work from a primitive array
 * into a {@code NativeImg}. It is the counterpart of {@link RangeCopier}.
 * <p>
 * Only the part of the block that lies inside the image is written; the rest
 * of the block is ignored (clipped).
 * <p>
 * The static {@link RangeWriter#create} method will pick the correct
 * implementation for a given {@link NativeImg}.
 *
 * @param <S>
 * 		the source type, a primitive array type, e.g., {@code byte[]}.
 */
interface RangeWriter< S >
{
	/**
	 * Write the {@code src} array, interpreted as a block of the given
	 * {@code size}, into the dest image, starting at {@code destPos}.
	 *
	 * @param destPos
	 * 		min coordinates of the block in the dest Img.
	 * @param src
	 * 		source array. Type is {@code byte[]}, {@code float[]}, etc,
	 * 		corresponding to the dest Img's native type.
	 * @param size
	 * 		dimensions of the block.
	 */
	void write( long[] destPos, S src, int[] size );

	/**
	 * Return a new independent instance of this {@code RangeWriter}. This is
	 * used for multi-threading. The new instance works on the same dest image,
	 * but has independent internal state.
	 * <p>
	 * Instances may write concurrently, as long as they write disjoint blocks.
	 *
	 * @return new independent instance of this {@code RangeWriter}
	 */
	RangeWriter< S > newInstance();

	/**
	 * Create a {@code RangeWriter} for the given {@code NativeImg}.
	 *
	 * @param img
	 * 		the dest image
	 * @param memCopy
	 * 		copies pixel data into the image. Its target type {@code T} is the
	 * 		image's access type, which may be a {@code Buffer}.
	 * @param <S>
	 * 		the source type, always a primitive array type
	 * @param <T>
	 * 		backs the dest image's accesses, may be a primitive array or a {@code Buffer}.
	 */
	static < S, T > RangeWriter< S > create(
			final NativeImg< ?, ? > img,
			final MemCopy< S, T > memCopy )
	{
		if ( img instanceof AbstractCellImg )
			return new CellImgRangeWriter<>( ( AbstractCellImg< ?, ?, ?, ? > ) img, memCopy );
		else if ( img instanceof PlanarImg )
			return new PlanarImgRangeWriter<>( ( PlanarImg< ?, ? > ) img, memCopy );
		else if ( img instanceof ArrayImg )
			return new ArrayImgRangeWriter<>( ( ArrayImg< ?, ? > ) img, memCopy );
		else
			throw new IllegalArgumentException( "Unsupported image type: " + img.getClass().getName() );
	}
}
